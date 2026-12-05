package deltazero.amarok.ui;

import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.floatingactionbutton.FloatingActionButton;

import java.util.List;

import deltazero.amarok.AmarokActivity;
import deltazero.amarok.PrefMgr;
import deltazero.amarok.R;
import deltazero.amarok.StealthRule;

public class StealthRulesActivity extends AmarokActivity {

    private RecyclerView rvRules;
    private FloatingActionButton fabAdd;
    private StealthRulesAdapter adapter;
    private List<StealthRule> rulesList;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_stealth_rules);
        applyEdgeToEdgeInsets(findViewById(android.R.id.content));

        MaterialToolbar toolbar = findViewById(R.id.stealth_tb_toolbar);
        toolbar.setNavigationOnClickListener(v -> finish());

        rvRules = findViewById(R.id.stealth_rv_rules);
        fabAdd = findViewById(R.id.stealth_fab_add);
        fabAdd.setImageResource(R.drawable.ic_add_alarm);

        rulesList = PrefMgr.getStealthRules();
        rvRules.setLayoutManager(new LinearLayoutManager(this));
        adapter = new StealthRulesAdapter(this, rulesList, new StealthRulesAdapter.OnRuleActionListener() {
            @Override
            public void onEditRule(@NonNull StealthRule rule) {
                openRuleSheet(rule.id);
            }

            @Override
            public void onRulesUpdated() {
                reloadRules();
            }
        });
        rvRules.setAdapter(adapter);

        fabAdd.setOnClickListener(v -> openRuleSheet(null));
    }

    private void openRuleSheet(@Nullable String ruleId) {
        StealthRuleBottomSheet.newInstance(ruleId)
                .setOnRulesChangedListener(this::reloadRules)
                .show(getSupportFragmentManager(), "stealth_rule_sheet");
    }

    private void reloadRules() {
        rulesList = PrefMgr.getStealthRules();
        adapter.updateRules(rulesList);
    }
}
