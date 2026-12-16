package lab.flom.control;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.InputFilter;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import static lab.flom.control.AutomationStore.Rule;
import static lab.flom.control.PumpProgram.Step;

/** This screen edits recipes only. Hardware changes require the separate live review. */
final class AutomationScreen {
    private static final int WHITE = 0xffefefef, SUB = 0xffababab, MINT = 0xff42d2a9;
    private static final int CARD = 0xff232323, TINT = 0xff20342f, DANGER = 0xffff8982;
    private final Activity a;
    private final PumpConnection connection;
    private final Consumer<Rule> review;
    private final AutomationStore store;
    private final Dialog page;
    private final LinearLayout body;
    private final ScrollView scroll;
    private final TextView title;
    private final Button stop, primary;
    private final ArrayList<Step> steps = new ArrayList<>();
    private Rule original;
    private Boolean attach;
    private boolean editing, dirty;
    private int librarySize;

    AutomationScreen(Activity activity, PumpConnection connection, Consumer<Rule> review) {
        this.a = activity;
        this.connection = connection;
        this.review = review;
        store = new AutomationStore(a);
        page = new Dialog(a, android.R.style.Theme_Material_NoActionBar);
        Window window = page.getWindow();
        window.setDecorFitsSystemWindows(false);
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        FrameLayout root = new FrameLayout(a);
        root.setBackgroundColor(Color.BLACK);
        root.setOnApplyWindowInsetsListener((v, bars) -> {
            Insets in = bars.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout()
                    | WindowInsets.Type.ime());
            v.setPadding(in.left, in.top, in.right, in.bottom);
            return bars;
        });
        LinearLayout column = column();
        root.addView(column, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER_HORIZONTAL));
        root.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob) -> {
            int width = Math.min(dp(660), r - l - v.getPaddingLeft() - v.getPaddingRight());
            if (width > 0 && column.getLayoutParams().width != width) {
                var lp = column.getLayoutParams();
                lp.width = width;
                column.setLayoutParams(lp);
            }
        });

        LinearLayout bar = row();
        bar.setPadding(dp(10), dp(4), dp(16), dp(2));
        Button back = button("←", WHITE, Color.TRANSPARENT, this::back);
        back.setTextSize(27);
        back.setContentDescription(str(R.string.back));
        bar.addView(back, new LinearLayout.LayoutParams(dp(52),dp(48)));
        bar.addView(new View(a), new LinearLayout.LayoutParams(0,1,1));
        stop = button(str(R.string.stop), DANGER, 0xff3a2020, () -> {
            page.dismiss();
            connection.act(PumpText.msg("停止", "Stop"), true, PumpSession::stop);
        });
        bar.addView(stop, new LinearLayout.LayoutParams(-2,dp(48)));
        column.addView(bar, full(0));
        scroll = new ScrollView(a);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setClipToPadding(false);
        LinearLayout content = column();
        content.setPadding(dp(20),dp(3),dp(20),dp(16));
        title = label("", 30, WHITE);
        title.setPadding(dp(7),0,dp(7),dp(2));
        title.setAccessibilityHeading(true);
        content.addView(title, full(0));
        body = column();
        content.addView(body, full(0));
        scroll.addView(content);
        column.addView(scroll, new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout footer = column();
        footer.setPadding(dp(31),dp(8),dp(31),dp(15));
        primary = button("", 0xff062d22, MINT, () -> {
            if (editing) nameRule();
            else edit(null);
        });
        primary.setTextSize(17);
        primary.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        primary.setMinHeight(dp(52));
        primary.setMinimumHeight(dp(52));
        footer.addView(primary, full(0));
        column.addView(footer, full(0));
        page.setContentView(root);
        page.setCancelable(false);
        page.setCanceledOnTouchOutside(false);
    }

    void open(Rule target) {
        try {
            List<Rule> rules = store.all();
            librarySize = rules.size();
            if (target != null || rules.isEmpty()) edit(target);
            else library(rules);
            updateStatus();
            page.show();
            page.getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::back);
            page.getWindow().setLayout(-1,-1);
        } catch (IllegalStateException | ClassCastException e) {
            toast(R.string.auto_error);
        }
    }

    void close() { page.dismiss(); }

    void updateStatus() {
        boolean running = connection.reading.status != null
                && connection.reading.status.mode == FlomProtocol.Mode.RUNNING;
        stop.setVisibility(connection.connected && (running || connection.reading.status == null)
                ? View.VISIBLE : View.GONE);
        stop.setContentDescription((running ? str(R.string.auto_running_label) : str(R.string.unknown_status))
                + " · " + str(R.string.stop));
    }

    private void back() {
        if (!editing) { close(); return; }
        Runnable leave = () -> {
            if (librarySize == 0) close();
            else library(store.all());
        };
        if (dirty) new AlertDialog.Builder(a).setMessage(R.string.auto_discard)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.auto_discard_yes, (d,w) -> leave.run()).show();
        else leave.run();
    }

    private void library(List<Rule> rules) {
        editing = dirty = false;
        librarySize = rules.size();
        title.setText(R.string.auto_library);
        primary.setText(R.string.auto_new);
        stylePrimary(true);
        body.removeAllViews();
        for (Rule rule : rules) {
            LinearLayout card = column();
            card.setPadding(dp(15), dp(13), dp(15), dp(13));
            card.setBackground(shape(CARD,22));
            LinearLayout name = row();
            TextView heading = label(rule.name(),19,WHITE);
            heading.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            name.addView(heading, weight());
            Button more = button("•••", SUB, Color.TRANSPARENT, () -> ruleMenu(rule));
            more.setContentDescription(rule.name() + " · " + str(R.string.auto_options));
            name.addView(more, new LinearLayout.LayoutParams(dp(52),dp(48)));
            card.addView(name, full(0));
            String summary = a.getString(R.string.auto_summary, triggerTitle(rule.attach()),
                    rule.plan().steps().size(), PumpProgram.duration(rule.plan().totalSeconds()));
            card.addView(label(summary,14,SUB),full(0));
            LinearLayout actions = row();
            Button edit = button(str(R.string.auto_rename_edit),WHITE,0xff353535,() -> edit(rule));
            actions.addView(edit, new LinearLayout.LayoutParams(0,-2,1));
            var wide = new LinearLayout.LayoutParams(0,-2,1.6f);
            wide.setMarginStart(dp(9));
            actions.addView(button(str(R.string.auto_review),MINT,TINT,() -> {
                if (!connection.canRun(rule.attach())) {
                    toast(rule.attach() ? R.string.auto_running_first : R.string.auto_stop_first);
                    return;
                }
                close();
                review.accept(rule);
            }),wide);
            card.addView(actions,full(15));
            body.addView(card, full(16));
        }
        scroll.scrollTo(0,0);
    }

    private void ruleMenu(Rule rule) {
        new AlertDialog.Builder(a).setTitle(rule.name())
                .setItems(new String[]{str(R.string.auto_rename_edit),str(R.string.auto_delete)}, (d,w) -> {
                    if (w == 0) edit(rule);
                    else new AlertDialog.Builder(a).setMessage(a.getString(R.string.auto_delete_rule,rule.name()))
                            .setNegativeButton(R.string.cancel,null)
                            .setPositiveButton(R.string.auto_delete,(dialog,which) -> {
                                try {
                                    store.delete(rule.id());
                                    List<Rule> rules = store.all();
                                    librarySize = rules.size();
                                    if (rules.isEmpty()) edit(null);
                                    else library(rules);
                                } catch (IllegalStateException e) { toast(R.string.auto_error); }
                            }).show();
                }).show();
    }

    private void edit(Rule rule) {
        original = rule;
        editing = true;
        dirty = false;
        steps.clear();
        attach = rule == null ? null : rule.attach();
        if (rule != null) steps.addAll(rule.plan().steps());
        title.setText(rule == null ? R.string.auto_new : R.string.auto_edit);
        primary.setText(rule == null ? R.string.auto_new_short : R.string.auto_save);
        drawEditor();
        scroll.scrollTo(0,0);
    }

    private void stylePrimary(boolean enabled) {
        primary.setEnabled(enabled);
        primary.setBackground(ripple(enabled ? MINT : 0xff063e30, 18));
        primary.setTextColor(enabled ? 0xff062d22 : 0xff86a99f);
    }

    private void drawEditor() {
        body.removeAllViews();
        stylePrimary(attach != null && !steps.isEmpty());
        section(R.string.auto_when, null);
        if (attach == null) addRow(R.string.auto_add_trigger, () -> chooseTrigger(false));
        else {
            LinearLayout trigger = tile();
            trigger.addView(badge(attach ? "◷" : "▶", MINT));
            trigger.addView(lines(triggerTitle(attach), triggerNote(attach)),weight());
            trigger.addView(label("›",24,SUB));
            action(trigger, () -> chooseTrigger(false));
            body.addView(trigger,full(0));
        }
        section(R.string.auto_then, steps.isEmpty() ? null :
                a.getString(R.string.auto_total, PumpProgram.duration(new PumpProgram(steps).totalSeconds())));
        for (int n=0; n<steps.size(); n++) {
            int i = n;
            Step step = steps.get(i);
            LinearLayout item = tile();
            item.addView(badge(Integer.toString(i+1),MINT));
            String what = i == 0 && Boolean.TRUE.equals(attach) ? str(R.string.auto_keep)
                    : a.getString(R.string.auto_flow,FlomProtocol.flowText(step.flow()));
            LinearLayout detail = lines(what,PumpProgram.duration(step.seconds()));
            item.addView(detail,weight());
            item.setContentDescription(a.getString(R.string.auto_action_count, i+1,what)
                    + " · " + PumpProgram.duration(step.seconds()));
            action(item, () -> step(i));
            Button menu = button("•••",SUB,Color.TRANSPARENT,() -> stepMenu(i));
            menu.setContentDescription(a.getString(R.string.auto_action_options,i+1));
            item.addView(menu,new LinearLayout.LayoutParams(dp(48),dp(48)));
            body.addView(item,full(i==0?0:8));
        }
        if (steps.size() < PumpProgram.MAX_STEPS) addRow(R.string.auto_add_action, () -> {
            if (attach == null) chooseTrigger(true);
            else step(steps.size());
        });
        if (!steps.isEmpty()) {
            LinearLayout end = tile();
            end.addView(badge("■",DANGER));
            end.addView(lines(str(R.string.auto_end),str(R.string.auto_end_note)),weight());
            body.addView(end,full(8));
            if (steps.size() > 1) {
                TextView note = label(str(R.string.auto_transition),13,SUB);
                note.setPadding(dp(14),0,dp(14),0);
                body.addView(note,full(12));
            }
        }
    }

    private void chooseTrigger(boolean addAfter) {
        LinearLayout choices = column();
        choices.setPadding(dp(14),dp(10),dp(14),dp(16));
        ScrollView wrapper = new ScrollView(a);
        wrapper.addView(choices);
        AlertDialog dialog = new AlertDialog.Builder(a).setTitle(R.string.auto_add_trigger)
                .setView(wrapper).setNegativeButton(R.string.cancel,null).create();
        for (boolean running : new boolean[]{false,true}) {
            LinearLayout choice = tile();
            choice.addView(badge(running ? "◷" : "▶",MINT));
            choice.addView(lines(triggerTitle(running),triggerNote(running)),weight());
            action(choice, () -> {
                dialog.dismiss();
                if (attach != null && attach != running && !steps.isEmpty()) {
                    // Never expose a placeholder flow from a "keep current" action as a real target.
                    Step first = steps.get(0);
                    Step initial = new Step(running ? first.flow() : defaultFlow(),first.seconds());
                    StepSheet.show(a, initial, running, true, updated -> {
                        steps.set(0,updated);
                        attach = running;
                        changed();
                    });
                    return;
                }
                attach = running;
                changed();
                if (addAfter) step(steps.size());
            });
            choices.addView(choice,full(8));
        }
        dialog.show();
    }

    private int defaultFlow() {
        int current = connection.reading.settings == null ? 0 : connection.reading.settings.flow;
        return FlomProtocol.validFlow(current) ? current : 100;
    }

    private void step(int i) {
        boolean existing = i < steps.size();
        Step initial;
        if (existing) initial = steps.get(i);
        else if (i == 0 || (i == 1 && Boolean.TRUE.equals(attach))) initial = new Step(defaultFlow(),60);
        else initial = steps.get(i-1);
        StepSheet.show(a, initial, Boolean.TRUE.equals(attach) && i==0, existing, result -> {
            if (existing) steps.set(i,result);
            else steps.add(result);
            changed();
            if (!existing) scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
        });
    }

    private void stepMenu(int i) {
        ArrayList<String> items = new ArrayList<>();
        ArrayList<Runnable> handlers = new ArrayList<>();
        items.add(str(R.string.auto_rename_edit));
        handlers.add(() -> step(i));
        int firstMovable = Boolean.TRUE.equals(attach) ? 1 : 0;
        if (i > firstMovable) {
            items.add(str(R.string.auto_up));
            handlers.add(() -> { java.util.Collections.swap(steps,i,i-1); changed(); });
        }
        if (i >= firstMovable && i < steps.size()-1) {
            items.add(str(R.string.auto_down));
            handlers.add(() -> { java.util.Collections.swap(steps,i,i+1); changed(); });
        }
        if (i >= firstMovable || steps.size() == 1) {
            items.add(str(R.string.auto_remove));
            handlers.add(() -> { steps.remove(i); changed(); });
        }
        new AlertDialog.Builder(a).setTitle(a.getString(R.string.auto_action_options,i+1))
                .setItems(items.toArray(new String[0]),(d,w) -> handlers.get(w).run())
                .setNegativeButton(R.string.cancel,null).show();
    }

    private void changed() {
        dirty = true;
        drawEditor();
    }

    private void nameRule() {
        if (attach == null || steps.isEmpty()) return;
        EditText input = new EditText(a);
        input.setSingleLine(true);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(40)});
        input.setHint(R.string.auto_name);
        input.setText(original == null ? a.getString(R.string.auto_default_name,librarySize+1) : original.name());
        input.setSelectAllOnFocus(true);
        LinearLayout box = column();
        box.setPadding(dp(22),dp(8),dp(22),0);
        box.addView(input,full(0));
        AlertDialog dialog = new AlertDialog.Builder(a).setTitle(R.string.auto_name)
                .setView(box).setNegativeButton(R.string.cancel,null)
                .setPositiveButton(R.string.auto_save,null).show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            try {
                store.save(original == null ? null : original.id(), input.getText().toString(),
                        attach, new PumpProgram(steps));
                dialog.dismiss();
                library(store.all());
                toast(R.string.auto_created);
            } catch (IllegalArgumentException e) {
                input.setError(str(R.string.auto_name_error));
            } catch (IllegalStateException e) { toast(R.string.auto_error); }
        });
    }

    private String triggerTitle(boolean running) {
        return str(running ? R.string.auto_trigger_running : R.string.auto_trigger_stopped);
    }

    private String triggerNote(boolean running) {
        return str(running ? R.string.auto_trigger_running_note : R.string.auto_trigger_stopped_note);
    }

    private void section(int heading, String detail) {
        LinearLayout section = row();
        section.setPadding(dp(15),0,dp(12),dp(13));
        TextView label = label(str(heading),17,WHITE);
        label.setAccessibilityHeading(true);
        section.addView(label,weight());
        if (detail != null) section.addView(label(detail,13,SUB));
        body.addView(section,full(30));
    }

    private void addRow(int text, Runnable tap) {
        LinearLayout add = tile();
        add.addView(badge("+",MINT));
        add.addView(label(str(text),17,MINT),weight());
        action(add,tap);
        body.addView(add,full(!steps.isEmpty() && text==R.string.auto_add_action?8:0));
    }

    private LinearLayout tile() {
        LinearLayout tile = row();
        tile.setMinimumHeight(dp(70));
        tile.setPadding(dp(20),dp(11),dp(15),dp(11));
        tile.setBackground(shape(CARD,21));
        return tile;
    }

    private void action(LinearLayout target, Runnable tap) {
        target.setBackground(ripple(CARD,21));
        target.setOnClickListener(v -> tap.run());
        target.setFocusable(true);
    }

    private LinearLayout lines(String heading, String detail) {
        LinearLayout lines = column();
        lines.addView(label(heading,16,WHITE),full(0));
        lines.addView(label(detail,13,SUB),full(4));
        return lines;
    }

    private TextView badge(String icon, int color) {
        TextView chip = label(icon, icon.equals("+") ? 21 : 13,color);
        chip.setGravity(Gravity.CENTER);
        chip.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        chip.setBackground(shape(color==DANGER ? 0xff3d292a : TINT,11));
        var size = new LinearLayout.LayoutParams(dp(30),dp(30));
        size.setMarginEnd(dp(15));
        chip.setLayoutParams(size);
        return chip;
    }

    private Button button(String title,int color,int background,Runnable click) {
        Button b = new Button(a);
        b.setAllCaps(false);
        b.setText(title);
        b.setTextSize(15);
        b.setTextColor(color);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinimumHeight(dp(48));
        b.setPadding(dp(9),dp(5),dp(9),dp(5));
        b.setStateListAnimator(null);
        b.setBackground(ripple(background,18));
        b.setOnClickListener(v -> click.run());
        return b;
    }

    private RippleDrawable ripple(int color, int radius) {
        return new RippleDrawable(ColorStateList.valueOf(0x28ffffff),shape(color,radius),shape(WHITE,radius));
    }

    private GradientDrawable shape(int color,int radius) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(dp(radius));
        return bg;
    }

    private LinearLayout row() {
        LinearLayout row = new LinearLayout(a);
        row.setGravity(Gravity.CENTER_VERTICAL);
        return row;
    }

    private LinearLayout column() {
        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        return col;
    }

    private LinearLayout.LayoutParams full(int top) {
        var lp = new LinearLayout.LayoutParams(-1,-2);
        lp.topMargin = dp(top);
        return lp;
    }

    private LinearLayout.LayoutParams weight() { return new LinearLayout.LayoutParams(0,-2,1); }

    private TextView label(String value,int size,int color) {
        TextView t = new TextView(a);
        t.setText(value);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setIncludeFontPadding(false);
        return t;
    }

    private String str(int res) { return a.getString(res); }
    private int dp(int unit) { return Math.round(unit * a.getResources().getDisplayMetrics().density); }
    private void toast(int text) { Toast.makeText(a,text,Toast.LENGTH_LONG).show(); }
}
