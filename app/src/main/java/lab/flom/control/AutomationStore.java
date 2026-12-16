package lab.flom.control;

import android.app.Activity;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Persistent, named automation plans stored in the activity's private preferences. */
final class AutomationStore {
    private static final String RULES_KEY = "automationRules";
    private static final String MIGRATED_KEY = "automationRulesMigrated140";
    private static final String LEGACY_MANUAL = "recipe";
    private static final String LEGACY_RUNNING = "runningRecipe";

    record Rule(String id, String name, boolean attach, PumpProgram plan) { }

    private final Activity activity;
    private final SharedPreferences preferences;

    AutomationStore(Activity a) {
        if (a == null) throw new IllegalArgumentException("Activity is required");
        activity = a;
        preferences = a.getPreferences(0);
    }

    synchronized List<Rule> all() {
        return List.copyOf(readAndMigrate());
    }

    synchronized Rule save(String id, String name, boolean attach, PumpProgram plan) {
        String cleanName = validateName(name);
        if (plan == null) throw new IllegalArgumentException("Plan is required");
        List<Rule> rules = readAndMigrate();
        String stableId = id == null ? UUID.randomUUID().toString() : id;
        if (stableId.isBlank()) throw new IllegalArgumentException("Rule id is required");
        Rule saved = new Rule(stableId, cleanName, attach, plan);
        rules.removeIf(rule -> rule.id().equals(stableId));
        rules.add(0, saved);
        writeRules(rules);
        return saved;
    }

    synchronized void delete(String id) {
        if (id == null) return;
        List<Rule> rules = readAndMigrate();
        if (rules.removeIf(rule -> rule.id().equals(id))) writeRules(rules);
    }

    private List<Rule> readAndMigrate() {
        List<Rule> rules = readRules();
        if (!preferences.getBoolean(MIGRATED_KEY, false)) {
            String manual = legacyString(LEGACY_MANUAL);
            String running = legacyString(LEGACY_RUNNING);
            if (manual != null) addLegacy(rules, manual, activity.getString(R.string.legacy_manual), false);
            if (running != null) addLegacy(rules, running, activity.getString(R.string.legacy_running), true);
            rules.sort((left, right) -> Boolean.compare(left.attach(), right.attach()));
            // Mark even when legacy data is missing or invalid, so deleting a migrated rule
            // can never cause it to reappear on the next read.
            persist(rules, true);
        }
        return rules;
    }

    private void addLegacy(List<Rule> rules, String encoded, String name, boolean attach) {
        try {
            String cleanName = validateName(name);
            PumpProgram plan = PumpProgram.decode(encoded);
            rules.add(new Rule(UUID.randomUUID().toString(), cleanName, attach, plan));
        } catch (RuntimeException ignored) {
            // A bad legacy value is isolated; other rules and the migration marker survive.
        }
    }

    private List<Rule> readRules() {
        final String encoded;
        try {
            encoded = preferences.getString(RULES_KEY, null);
        } catch (ClassCastException e) {
            throw new IllegalStateException("Automation rules storage is corrupted", e);
        }
        if (encoded == null) return new ArrayList<>();
        final JSONArray array;
        try {
            array = new JSONArray(encoded);
        } catch (JSONException | ClassCastException e) {
            throw new IllegalStateException("Automation rules storage is corrupted", e);
        }
        ArrayList<Rule> rules = new ArrayList<>();
        for (int i = 0; i < array.length(); i++) {
            try {
                JSONObject item = array.getJSONObject(i);
                String id = item.getString("id");
                String name = validateName(item.getString("name"));
                boolean attach = item.getBoolean("attach");
                PumpProgram plan = PumpProgram.decode(item.getString("plan"));
                if (id.isBlank()) continue;
                rules.add(new Rule(id, name, attach, plan));
            } catch (RuntimeException | JSONException ignored) {
                // A malformed rule does not hide valid siblings.
            }
        }
        return rules;
    }

    private String legacyString(String key) {
        try {
            return preferences.getString(key, null);
        } catch (ClassCastException ignored) {
            return null;
        }
    }

    private void writeRules(List<Rule> rules) {
        persist(rules, preferences.getBoolean(MIGRATED_KEY, false));
    }

    private void persist(List<Rule> rules, boolean migrated) {
        JSONArray array = new JSONArray();
        for (Rule rule : rules) {
            JSONObject item = new JSONObject();
            try {
                item.put("id", rule.id());
                item.put("name", rule.name());
                item.put("attach", rule.attach());
                item.put("plan", rule.plan().encode());
                array.put(item);
            } catch (JSONException e) {
                throw new IllegalStateException("Could not encode automation rule", e);
            }
        }
        SharedPreferences.Editor editor = preferences.edit().putString(RULES_KEY, array.toString());
        if (migrated) editor.putBoolean(MIGRATED_KEY, true);
        if (!editor.commit()) throw new IllegalStateException("Could not save automation rules");
    }

    private static String validateName(String name) {
        if (name == null) throw new IllegalArgumentException("Rule name is required");
        String clean = name.trim();
        if (clean.isEmpty()) throw new IllegalArgumentException("Rule name cannot be blank");
        if (clean.length() > 40) throw new IllegalArgumentException("Rule name exceeds 40 characters");
        return clean;
    }
}
