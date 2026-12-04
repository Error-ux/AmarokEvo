package deltazero.amarok.ui;

import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.net.Uri;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.widget.PopupMenu;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textview.MaterialTextView;

import java.io.File;
import java.nio.file.Paths;
import java.util.Collections;
import java.util.LinkedList;
import java.util.Objects;
import java.util.Set;

import deltazero.amarok.filehider.ChmodFileHider;
import deltazero.amarok.filehider.NoMediaFileHider;
import deltazero.amarok.filehider.ObfuscateFileHider;
import deltazero.amarok.utils.FileTreeHelper;
import deltazero.amarok.PrefMgr;
import deltazero.amarok.R;

public class FileListAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    public final LinkedList<String> lsPath;
    private final LayoutInflater inflater;
    private final Context context;

    private final int TYPE_FILE_ITEM = 0;
    private final int TYPE_FOOTAGE = 1;

    public FileListAdapter(Context context) {
        inflater = LayoutInflater.from(context);
        lsPath = new LinkedList<>(deltazero.amarok.utils.SecurityUtil.isDecoyMode() ? java.util.Collections.emptyList() : PrefMgr.getHideFilePath());
        this.context = context;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        if (viewType == TYPE_FOOTAGE)
            return new FootageHolder(inflater.inflate(R.layout.item_hidefiles_footage, parent, false), this);
        return new FileListHolder(inflater.inflate(R.layout.item_hidefiles, parent, false), this);
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        if (position < lsPath.size()) {
            String currPath = lsPath.get(position);
            FileListHolder fileHolder = (FileListHolder) holder;
            
            String name = currPath;
            if (name.endsWith(File.separator) && name.length() > 1) {
                name = name.substring(0, name.length() - 1);
            }
            int lastSlash = name.lastIndexOf(File.separator);
            if (lastSlash != -1 && lastSlash < name.length() - 1) {
                name = name.substring(lastSlash + 1);
            }
            final String displayFolderName = name;
            fileHolder.tvFolderName.setText(displayFolderName);
            fileHolder.tvPath.setText(currPath);

            // Clicking the folder item navigates to the Video & File Tree Explorer
            fileHolder.llPathItem.setOnClickListener(v -> FileTreeActivity.start(context, currPath));

            // Subfolders / Tree Explorer icon action
            fileHolder.btnSubfolders.setOnClickListener(v -> FileTreeActivity.start(context, currPath));
            androidx.appcompat.widget.TooltipCompat.setTooltipText(fileHolder.btnSubfolders, "Explore files");

            // Check if folder is currently hidden in tracked state
            boolean isFolderHidden = PrefMgr.getCurrentlyHiddenPaths().contains(currPath);
            if (!isFolderHidden) {
                // Exposed / Visible state: Show "Hide" eye action button
                fileHolder.btnVisibility.setIconResource(R.drawable.visibility_off_24dp);
                fileHolder.btnVisibility.setIconTint(context.getColorStateList(R.color.midnight_on_surface_variant));
            } else {
                // Locked / Hidden state: Show "Reveal" padlock action button
                fileHolder.btnVisibility.setIconResource(R.drawable.lock_black_24dp);
                fileHolder.btnVisibility.setIconTint(context.getColorStateList(R.color.midnight_primary));
            }

            // Always display all 4 icon buttons prominently
            fileHolder.btnOpen.setVisibility(View.VISIBLE);
            fileHolder.btnDelete.setVisibility(View.VISIBLE);
            androidx.appcompat.widget.TooltipCompat.setTooltipText(fileHolder.btnOpen, "Open in File Manager");
            androidx.appcompat.widget.TooltipCompat.setTooltipText(fileHolder.btnVisibility, isFolderHidden ? "Unlock / Show" : "Lock / Hide");
            androidx.appcompat.widget.TooltipCompat.setTooltipText(fileHolder.btnDelete, "Remove from Amarok");

            // Open Folder action: Allow exploring in Amarok or opening in external app
            fileHolder.btnOpen.setOnClickListener(v -> {
                String[] options = {"Explore in Amarok", "Open with External App"};
                new MaterialAlertDialogBuilder(context)
                        .setTitle(displayFolderName)
                        .setItems(options, (dialog, which) -> {
                            if (which == 0) {
                                FileTreeActivity.start(context, currPath);
                            } else {
                                FileTreeHelper.openFolderInFileManager(context, new File(currPath));
                            }
                        })
                        .show();
            });

            // Delete action
            Runnable deleteFolderAction = () -> {
                new MaterialAlertDialogBuilder(context)
                        .setTitle(R.string.remove_hide_path)
                        .setMessage(context.getString(R.string.remove_hide_path_description, currPath))
                        .setPositiveButton(R.string.confirm, (dialog, which) -> {
                            Set<String> hideFilePath = PrefMgr.getHideFilePath();
                            hideFilePath.remove(currPath);
                            PrefMgr.setHideFilePath(hideFilePath);

                            // Clean from hidden paths state if deleted
                            Set<String> currentlyHidden = PrefMgr.getCurrentlyHiddenPaths();
                            currentlyHidden.remove(currPath);
                            PrefMgr.setCurrentlyHiddenPaths(currentlyHidden);

                            lsPath.remove(currPath);
                            notifyDataSetChanged();
                        })
                        .setNegativeButton(R.string.cancel, null)
                        .show();
            };
            fileHolder.btnDelete.setOnClickListener(v -> deleteFolderAction.run());

            // Toggle visibility in background thread
            fileHolder.btnVisibility.setOnClickListener(v -> {
                v.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                boolean isHidden = PrefMgr.getCurrentlyHiddenPaths().contains(currPath);
                deltazero.amarok.utils.AppExecutors.io().execute(() -> {
                    try {
                        if (!isHidden) {
                            PrefMgr.getFileHider(context).hide(Collections.singleton(currPath));
                            deltazero.amarok.utils.AppExecutors.postToMain(() -> {
                                Set<String> currentlyHidden = PrefMgr.getCurrentlyHiddenPaths();
                                currentlyHidden.add(currPath);
                                PrefMgr.setCurrentlyHiddenPaths(currentlyHidden);
                                notifyDataSetChanged();
                                Toast.makeText(context, "Path hidden", Toast.LENGTH_SHORT).show();
                            });
                        } else {
                            PrefMgr.getFileHider(context).unhide(Collections.singleton(currPath));
                            deltazero.amarok.utils.AppExecutors.postToMain(() -> {
                                Set<String> currentlyHidden = PrefMgr.getCurrentlyHiddenPaths();
                                currentlyHidden.remove(currPath);
                                PrefMgr.setCurrentlyHiddenPaths(currentlyHidden);
                                notifyDataSetChanged();
                                Toast.makeText(context, "Path revealed", Toast.LENGTH_SHORT).show();
                            });
                        }
                    } catch (Exception e) {
                        Log.e("FileListAdapter", "Visibility toggle failed", e);
                        deltazero.amarok.utils.AppExecutors.postToMain(() ->
                                Toast.makeText(context, "Operation failed", Toast.LENGTH_SHORT).show()
                        );
                    }
                });
            });

            // Tree button opens the Video & File Tree Explorer
            fileHolder.btnSubfolders.setOnClickListener(v -> FileTreeActivity.start(context, currPath));

            fileHolder.btnDelete.setOnClickListener(v -> {
                new MaterialAlertDialogBuilder(context)
                        .setTitle(R.string.remove_hide_path)
                        .setMessage(context.getString(R.string.remove_hide_path_description, currPath))
                        .setPositiveButton(R.string.confirm, (dialog, which) -> {
                            Set<String> hideFilePath = PrefMgr.getHideFilePath();
                            hideFilePath.remove(currPath);
                            PrefMgr.setHideFilePath(hideFilePath);

                            // Clean from hidden paths state if deleted
                            Set<String> currentlyHidden = PrefMgr.getCurrentlyHiddenPaths();
                            currentlyHidden.remove(currPath);
                            PrefMgr.setCurrentlyHiddenPaths(currentlyHidden);

                            lsPath.remove(currPath);
                            notifyDataSetChanged();
                        })
                        .setNegativeButton(R.string.cancel, null)
                        .show();
            });
        }
    }

    @Override
    public int getItemCount() {
        return lsPath.size() + 1;
    }

    @Override
    public int getItemViewType(int position) {
        if (position == lsPath.size())
            return TYPE_FOOTAGE;
        return TYPE_FILE_ITEM;
    }

    public static class FileListHolder extends RecyclerView.ViewHolder {

        public MaterialTextView tvFolderName, tvPath;
        public LinearLayout llPathItem;
        public MaterialButton btnVisibility, btnOpen, btnSubfolders, btnDelete, btnMore;

        public FileListHolder(@NonNull View itemView, FileListAdapter adapter) {
            super(itemView);
            tvFolderName = itemView.findViewById(R.id.hidefile_tv_foldername);
            tvPath = itemView.findViewById(R.id.hidefile_tv_path);
            llPathItem = itemView.findViewById(R.id.hideapp_ll_pathitem);
            btnVisibility = itemView.findViewById(R.id.hidefile_btn_visibility);
            btnOpen = itemView.findViewById(R.id.hidefile_btn_open);
            btnSubfolders = itemView.findViewById(R.id.hidefile_btn_subfolders);
            btnDelete = itemView.findViewById(R.id.hidefile_btn_delete);
            btnMore = itemView.findViewById(R.id.hidefile_btn_more);
        }
    }

    public class FootageHolder extends RecyclerView.ViewHolder {

        public FootageHolder(@NonNull View itemView, FileListAdapter adapter) {
            super(itemView);

            MaterialButton btAddFolder = itemView.findViewById(R.id.hidefiles_bt_add_folder);
            btAddFolder.setOnLongClickListener(new View.OnLongClickListener() {
                @Override
                public boolean onLongClick(View v) {
                    MaterialAlertDialogBuilder alertBuilder = new MaterialAlertDialogBuilder(itemView.getContext())
                            .setTitle(R.string.manually_set_path)
                            .setMessage(R.string.manually_set_path_description)
                            .setNeutralButton(R.string.cancel, null);

                    View dlPathInput = LayoutInflater.from(alertBuilder.getContext()).inflate(R.layout.dialog_path_input, null);
                    EditText etPathInput = dlPathInput.findViewById(R.id.dialog_path_input_et_input);
                    etPathInput.setHint(Environment.getExternalStorageDirectory().getPath() + "/...");

                    alertBuilder.setView(dlPathInput)
                            .setPositiveButton(R.string.confirm, (dialog, which) -> {
                                String input = Objects.requireNonNull(etPathInput.getText()).toString();

                                /* Check for experiment flags */
                                switch (input) {
                                    case "#nomedia-filehider" -> {
                                        PrefMgr.setFileHiderMode(NoMediaFileHider.class);
                                        Toast.makeText(context, "NoMedia filehider activated.", Toast.LENGTH_LONG).show();
                                        return;
                                    }
                                    case "#obfuscate-filehider" -> {
                                        PrefMgr.setFileHiderMode(ObfuscateFileHider.class);
                                        Toast.makeText(context, "Obfuscate filehider activated.", Toast.LENGTH_LONG).show();
                                        return;
                                    }
                                    case "#chmod-filehider" -> {
                                        PrefMgr.setFileHiderMode(ChmodFileHider.class);
                                        Toast.makeText(context, "Chmod filehider activated.", Toast.LENGTH_LONG).show();
                                        return;
                                    }
                                }

                                /* Check path availability */
                                try {
                                    Paths.get(input);
                                } catch (Exception e) {
                                    Log.w("FilePicker", String.format("Invalid path %s: ", input), e);
                                    Toast.makeText(context, R.string.invalid_path, Toast.LENGTH_SHORT).show();
                                    return;
                                }

                                Set<String> hideFilePaths = PrefMgr.getHideFilePath();
                                hideFilePaths.add(input);
                                PrefMgr.setHideFilePath(hideFilePaths);

                                lsPath.add(input);
                                adapter.notifyItemInserted(lsPath.size() - 1);
                            })
                            .show();
                    return true;
                }
            });

        }
    }

    private void showSubfoldersDialog(String parentPath) {
        FileTreeActivity.start(context, parentPath);
    }
}
