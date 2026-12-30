package lab.flom.control;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.function.Consumer;
import java.util.List;

/** A focused bottom sheet for editing one timed pump action. */
public final class StepSheet {
    private static final int BG = 0xff202020, FIELD = 0xff2a2a2a, TEXT = 0xfff4f4f4;
    private static final int MUTED = 0xffa7aaa9, MINT = 0xff43cfac, ERROR = 0xffff8a80;

    private StepSheet() {}

    public static void show(Activity activity, PumpProgram.Step initial, boolean keepCurrent,
                            boolean editing, Consumer<PumpProgram.Step> accept) {
        if (activity == null || initial == null || accept == null) throw new IllegalArgumentException("Arguments required");
        Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout sheet = new LinearLayout(activity);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setPadding(dp(activity, 24), dp(activity, 12), dp(activity, 24), dp(activity, 12));
        sheet.setBackground(round(BG, dp(activity, 28)));
        TextView grip = new TextView(activity); grip.setBackground(round(0xff666666, dp(activity, 3)));
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(dp(activity, 36), dp(activity, 5)); gp.gravity = Gravity.CENTER;
        sheet.addView(grip, gp);
        TextView title = text(activity, activity.getString(editing ? R.string.ss_title_edit : R.string.ss_title_add), 21, TEXT, true);
        title.setPadding(0, dp(activity, 18), 0, dp(activity, 18)); sheet.addView(title);

        EditText flow = null;
        if (!keepCurrent) {
            label(activity, sheet, R.string.ss_flow);
            flow = input(activity, FlomProtocol.flowText(initial.flow()), "0.010–2.000", InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
            flow.setContentDescription(activity.getString(R.string.ss_flow));
            sheet.addView(flow, match(activity, 52));
            addFlowChoices(activity, sheet, flow);
        } else {
            TextView keep = text(activity, activity.getString(R.string.ss_keep_current), 15, MUTED, false);
            keep.setPadding(0, 0, 0, dp(activity, 12)); sheet.addView(keep);
        }

        label(activity, sheet, R.string.ss_duration);
        int h = initial.seconds() / 3600, m = initial.seconds() / 60 % 60, s = initial.seconds() % 60;
        EditText hours = input(activity, Integer.toString(h), activity.getString(R.string.ss_range_hours), InputType.TYPE_CLASS_NUMBER);
        EditText minutes = input(activity, Integer.toString(m), activity.getString(R.string.ss_range_minutes), InputType.TYPE_CLASS_NUMBER);
        EditText seconds = input(activity, Integer.toString(s), activity.getString(R.string.ss_range_seconds), InputType.TYPE_CLASS_NUMBER);
        LinearLayout timeRow = new LinearLayout(activity); timeRow.setOrientation(LinearLayout.HORIZONTAL);
        addTimeField(activity, timeRow, hours, R.string.ss_hours); addTimeField(activity, timeRow, minutes, R.string.ss_minutes); addTimeField(activity, timeRow, seconds, R.string.ss_seconds);
        sheet.addView(timeRow);
        TextView error = text(activity, "", 13, ERROR, false); error.setVisibility(View.GONE);
        error.setPadding(0, dp(activity, 10), 0, 0); sheet.addView(error);

        LinearLayout buttons = new LinearLayout(activity); buttons.setGravity(Gravity.CENTER_VERTICAL); buttons.setPadding(0, dp(activity, 20), 0, 0);
        TextView cancel = button(activity, R.string.ss_cancel, false), confirm = button(activity, editing ? R.string.ss_done : R.string.ss_add, true);
        buttons.addView(cancel, new LinearLayout.LayoutParams(0, dp(activity, 48), 1));
        LinearLayout.LayoutParams submit = new LinearLayout.LayoutParams(0, dp(activity, 48), 1);
        submit.setMarginStart(dp(activity, 10));
        buttons.addView(confirm, submit);
        sheet.addView(buttons);
        cancel.setOnClickListener(v -> dialog.dismiss());
        EditText finalFlow = flow;
        confirm.setOnClickListener(v -> {
            error.setVisibility(View.GONE);
            try {
                int f = keepCurrent ? initial.flow() : PumpProgram.parseFlow(finalFlow.getText().toString());
                int hv = integer(hours, R.string.ss_hour_error);
                int mv = integer(minutes, R.string.ss_minute_error);
                int sv = integer(seconds, R.string.ss_second_error);
                if (hv < 0 || hv > 99) throw new FieldError(hours, R.string.ss_hour_error);
                if (mv < 0 || mv > 59) throw new FieldError(minutes, R.string.ss_minute_error);
                if (sv < 0 || sv > 59) throw new FieldError(seconds, R.string.ss_second_error);
                int total = hv * 3600 + mv * 60 + sv;
                if (total < 1 || total > 359999) { error.setText(R.string.ss_total_error); error.setVisibility(View.VISIBLE); return; }
                accept.accept(new PumpProgram.Step(f, total)); dialog.dismiss();
            } catch (FieldError e) { e.field.setError(activity.getString(e.message)); e.field.requestFocus(); }
            catch (IllegalArgumentException e) {
                if (finalFlow != null) { finalFlow.setError(activity.getString(R.string.ss_flow_error)); finalFlow.requestFocus(); }
            }
        });

        ScrollView scroll = new ScrollView(activity); scroll.setFillViewport(true); scroll.setClipToPadding(false);
        scroll.setPadding(0, 0, 0, dp(activity, 4)); scroll.addView(sheet);
        dialog.setContentView(scroll); dialog.setCanceledOnTouchOutside(true);
        Window w = dialog.getWindow(); if (w != null) { w.setBackgroundDrawableResource(android.R.color.transparent); w.setDimAmount(.48f); w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND); }
        dialog.show();
        if (w != null) {
            w.setBackgroundDrawableResource(android.R.color.transparent);
            w.setLayout(Math.min(activity.getResources().getDisplayMetrics().widthPixels - dp(activity, 16), dp(activity, 520)), WindowManager.LayoutParams.WRAP_CONTENT);
            w.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        }
    }

    static void addFlowChoices(Activity activity, LinearLayout sheet, EditText flow) {
        TextView heading = text(activity, activity.getString(R.string.flow_candidates), 13, MUTED, false);
        heading.setPadding(0, dp(activity, 10), 0, dp(activity, 4));
        sheet.addView(heading);
        List<Integer> choices = FlowHistory.candidates(activity);
        LinearLayout row = null;
        for (int i = 0; i < choices.size(); i++) {
            if (i % 3 == 0) {
                row = new LinearLayout(activity);
                LinearLayout.LayoutParams rp = match(activity, 50);
                sheet.addView(row, rp);
            }
            String value = FlomProtocol.flowText(choices.get(i));
            TextView chip = text(activity, value, 14, TEXT, false);
            chip.setGravity(Gravity.CENTER);
            chip.setBackground(round(FIELD, dp(activity, 10)));
            chip.setFocusable(true);
            chip.setOnClickListener(v -> {
                flow.setText(value);
                flow.setSelection(flow.length());
            });
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, dp(activity, 46), 1);
            if (i % 3 != 0) cp.leftMargin = dp(activity, 6);
            row.addView(chip, cp);
            if (i == choices.size() - 1) {
                for (int j = i % 3 + 1; j < 3; j++) {
                    View space = new View(activity);
                    LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(0, 1, 1);
                    sp.leftMargin = dp(activity, 6);
                    row.addView(space, sp);
                }
            }
        }
    }

    private static void label(Activity a, LinearLayout parent, int id) { TextView t = text(a, a.getString(id), 14, MUTED, true); t.setPadding(0, dp(a, 4), 0, dp(a, 8)); parent.addView(t); }
    private static void addTimeField(Activity a, LinearLayout row, EditText edit, int label) {
        LinearLayout col = new LinearLayout(a); col.setOrientation(LinearLayout.VERTICAL);
        TextView l = text(a, a.getString(label), 12, MUTED, false); l.setGravity(Gravity.CENTER);
        edit.setContentDescription(a.getString(label));
        edit.setGravity(Gravity.CENTER);
        col.addView(edit, match(a, 52)); col.addView(l, match(a, 24));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1); if (row.getChildCount() > 0) p.leftMargin = dp(a, 10); row.addView(col, p);
    }
    private static EditText input(Activity a, String value, String hint, int type) {
        EditText e = new EditText(a); e.setSingleLine(true); e.setText(value); e.setHint(hint); e.setHintTextColor(0xff777b79);
        e.setTextColor(TEXT); e.setTextSize(16); e.setInputType(type); e.setSelectAllOnFocus(true);
        e.setPadding(dp(a, 14), 0, dp(a, 14), 0); e.setBackground(round(FIELD, dp(a, 13))); e.setGravity(Gravity.CENTER_VERTICAL); return e;
    }
    private static TextView button(Activity a, int id, boolean primary) {
        TextView t = text(a, a.getString(id), 15, primary ? 0xff10241f : TEXT, true); t.setGravity(Gravity.CENTER);
        t.setFocusable(true);
        t.setBackground(round(primary ? MINT : FIELD, dp(a, 14)));
        return t;
    }
    private static TextView text(Activity a, String value, int size, int color, boolean bold) { TextView t = new TextView(a); t.setText(value); t.setTextSize(size); t.setTextColor(color); if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD); return t; }
    private static LinearLayout.LayoutParams match(Activity a, int height) { return new LinearLayout.LayoutParams(-1, dp(a, height)); }
    private static GradientDrawable round(int color, int radius) { GradientDrawable d = new GradientDrawable(); d.setColor(color); d.setCornerRadius(radius); return d; }
    private static int dp(Activity a, int value) { return (int) (value * a.getResources().getDisplayMetrics().density + .5f); }
    private static int integer(EditText field, int error) { String value = field.getText().toString().trim(); if (!value.matches("[0-9]+")) throw new FieldError(field, error); try { return Integer.parseInt(value); } catch (NumberFormatException ex) { throw new FieldError(field, error); } }
    private static final class FieldError extends RuntimeException { final EditText field; final int message; FieldError(EditText field, int message) { this.field = field; this.message = message; } }
}
