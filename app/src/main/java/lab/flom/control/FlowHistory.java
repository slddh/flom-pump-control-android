package lab.flom.control;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/** Local flow suggestions. Values are thousandths of a mL/min. */
public final class FlowHistory {
    private static final String PREFS = "flow_history", KEY = "recent";
    private static final int LIMIT = 8;
    private static final int[] COMMON = {100, 500, 1000, 2000};

    private FlowHistory() {}

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static synchronized List<Integer> recent(Context context) {
        LinkedHashSet<Integer> values = new LinkedHashSet<>();
        String raw;
        try { raw = prefs(context).getString(KEY, ""); }
        catch (ClassCastException e) { return List.of(); }
        for (String item : raw.split(",")) {
            try {
                int value = Integer.parseInt(item);
                if (FlomProtocol.validFlow(value)) values.add(value);
                if (values.size() == LIMIT) break;
            } catch (NumberFormatException ignored) { }
        }
        return new ArrayList<>(values);
    }

    /** History first, followed by the existing common choices without duplicates. */
    public static List<Integer> candidates(Context context) {
        LinkedHashSet<Integer> values = new LinkedHashSet<>(recent(context));
        for (int value : COMMON) values.add(value);
        return new ArrayList<>(values);
    }

    public static synchronized void record(Context context, int flow) {
        if (!FlomProtocol.validFlow(flow)) return;
        ArrayList<Integer> values = new ArrayList<>(recent(context));
        values.remove(Integer.valueOf(flow));
        values.add(0, flow);
        StringBuilder encoded = new StringBuilder();
        for (int i = 0; i < Math.min(LIMIT, values.size()); i++) {
            if (i > 0) encoded.append(',');
            encoded.append(values.get(i));
        }
        prefs(context).edit().putString(KEY, encoded.toString()).apply();
    }

    // Old builds stored recipes but did not keep a manual history.
    static synchronized void initialize(Context context, List<AutomationStore.Rule> rules) {
        if (prefs(context).contains(KEY)) return;
        for (int i = rules.size() - 1; i >= 0; i--) {
            AutomationStore.Rule r = rules.get(i);
            recordPlan(context, r.plan(), r.attach());
        }
    }

    /** When running, the first step already uses the current flow. */
    public static synchronized void recordPlan(Context context, PumpProgram program, boolean running) {
        if (program == null) return;
        for (int i = running ? 1 : 0; i < program.steps().size(); i++) {
            record(context, program.steps().get(i).flow());
        }
    }
}
