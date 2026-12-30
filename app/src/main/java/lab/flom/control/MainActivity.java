package lab.flom.control;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.LocaleManager;
import android.app.UiModeManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Bundle;
import android.os.Build;
import android.os.LocaleList;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import android.os.SystemClock;
import android.widget.ProgressBar;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import static lab.flom.control.FlomProtocol.*;

public final class MainActivity extends Activity {
    private static final int CARD = 0xff131f33, BORDER = 0xff3b4e69;
    private static final int TEXT = 0xfff3f8ff, MUTED = 0xffb6c8de, MINT = 0xffb9ffea;
    private static final int RED = 0xffffcfda, AMBER = 0xffffd493;
    private static final int BLUE_DARK = 0xff22344d, DISABLED = 0xffa5b4c9;
    private final SimpleDateFormat time = new SimpleDateFormat("HH:mm:ss", Locale.ROOT);
    private final Runnable redraw = this::render;
    private PumpConnection connection;
    private GlassAppearance glass;
    private Resources chinese, english;
    private boolean useEnglish;

    private TextView portLine, status, indicator, reported, setpoint, freshness, feedback;
    private Button connectButton, startButton, stopButton, flowButton, moreButton;
    private Button programButton;
    private LinearLayout programPanel, homeRules, ruleHeader;
    private AutomationStore rules;
    private ScrollView homeScroll;
    private TextView stepTitle, countdown, nextStep;
    private ProgressBar progressBar;
    private PumpProgram pendingReview;
    private AutomationStore.Rule pendingRule;
    private AutomationScreen automation;
    private final Runnable clockTick = this::renderProgress;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        connection = (PumpConnection) getLastNonConfigurationInstance();
        if (connection == null) connection = PumpConnection.running;
        if (connection == null) {
            connection = new PumpConnection(this, getPreferences(MODE_PRIVATE).getInt("stopBits", 2));
        }
        useEnglish = "en".equals(getString(R.string.language_code));
        chinese = resourcesFor("zh-Hans");
        english = resourcesFor("en");
        rules = new AutomationStore(this);
        buildScreen();
        loadHomeRules();
        connection.observe(redraw, useEnglish);
    }

    @Override public Object onRetainNonConfigurationInstance() { return connection; }

    @Override protected void onStart() {
        super.onStart();
        connection.setVisible(true);
        render();
    }

    @Override protected void onResume() {
        super.onResume();
        if (Build.VERSION.SDK_INT >= 34) {
            glass.setHighContrast(getSystemService(UiModeManager.class).getContrast() >= 0.33f);
        }
    }

    @Override protected void onStop() {
        countdown.removeCallbacks(clockTick);
        if (!isChangingConfigurations()) connection.setVisible(false);
        super.onStop();
    }

    @Override protected void onDestroy() {
        if (automation != null) automation.close();
        connection.clearObserver(redraw);
        if (!isChangingConfigurations()) connection.close();
        super.onDestroy();
    }

    private Resources resourcesFor(String tag) {
        Configuration configuration = new Configuration(getResources().getConfiguration());
        configuration.setLocales(LocaleList.forLanguageTags(tag));
        return createConfigurationContext(configuration).getResources();
    }

    private PumpText message(int id, Object... args) {
        return PumpText.msg(chinese.getString(id, args), english.getString(id, args));
    }

    private void switchLanguage() {
        getSystemService(LocaleManager.class).setApplicationLocales(
                LocaleList.forLanguageTags(useEnglish ? "zh-Hans" : "en"));
    }

    private void buildScreen() {
        getWindow().setDecorFitsSystemWindows(false);
        ScrollView scroll = new ScrollView(this);
        homeScroll = scroll;
        glass = new GlassAppearance(scroll);
        scroll.setFillViewport(true);
        scroll.setBackground(glass.background());
        scroll.setOnScrollChangeListener((view, x, y, oldX, oldY) -> glass.invalidateControls());
        scroll.setClipToPadding(false);
        scroll.setOnApplyWindowInsetsListener((view, insets) -> {
            android.graphics.Insets safe = insets.getInsets(WindowInsets.Type.systemBars()
                    | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
            view.setPadding(safe.left, safe.top, safe.right, safe.bottom);
            return insets;
        });
        LinearLayout content = column();
        content.setPadding(dp(16), dp(12), dp(16), dp(18));
        FrameLayout viewport = new FrameLayout(this);
        viewport.addView(content, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL));
        scroll.addView(viewport, new ScrollView.LayoutParams(-1, -2));
        setContentView(scroll);

        LinearLayout header = row();
        header.setGravity(Gravity.CENTER_VERTICAL);
        ImageView icon = new ImageView(this);
        icon.setImageResource(R.drawable.ic_pump);
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams iconSize = new LinearLayout.LayoutParams(dp(49), dp(49));
        iconSize.setMarginEnd(dp(12));
        header.addView(icon, iconSize);
        LinearLayout identity = column();
        identity.addView(text(getString(R.string.app_name), 25, TEXT, true));
        TextView model = text("SP-21-12S", 13, MUTED, false);
        model.setLetterSpacing(0.12f);
        identity.addView(model);
        LinearLayout.LayoutParams identityWidth = new LinearLayout.LayoutParams(0, -2, 1);
        identityWidth.setMarginEnd(dp(8));
        header.addView(identity, identityWidth);
        Button language = button(getString(R.string.language_toggle), BLUE_DARK, TEXT, this::switchLanguage);
        language.setContentDescription(getString(R.string.language_toggle_description));
        header.addView(language, new LinearLayout.LayoutParams(-2, dp(48)));
        content.addView(header);

        LinearLayout connectionRow = row();
        connectionRow.setGravity(Gravity.CENTER_VERTICAL);
        connectionRow.setPadding(dp(5), dp(2), 0, dp(2));
        addWithTop(content, connectionRow, 10);
        portLine = text("", 13, MUTED, false);
        LinearLayout.LayoutParams portWidth = new LinearLayout.LayoutParams(0, -2, 1);
        portWidth.rightMargin = dp(8);
        connectionRow.addView(portLine, portWidth);
        connectButton = glassButton(getString(R.string.connect_usb), GlassAppearance.Tone.NEUTRAL, TEXT, this::connectionDialog);
        connectionRow.addView(connectButton, new LinearLayout.LayoutParams(-2, dp(48)));

        LinearLayout panels = column();
        LinearLayout monitorColumn = column();
        LinearLayout controlsColumn = column();
        addWithTop(content, panels, 10);
        panels.addView(monitorColumn, new LinearLayout.LayoutParams(-1, -2));
        addWithTop(panels, controlsColumn, 8);

        LinearLayout monitor = card(monitorColumn, 0);
        monitor.addView(text(getString(R.string.live_status), 13, MUTED, false));
        LinearLayout statusRow = row();
        statusRow.setGravity(Gravity.CENTER_VERTICAL);
        indicator = text("", 14, MUTED, true);
        indicator.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        statusRow.addView(indicator, new LinearLayout.LayoutParams(dp(23), -2));
        status = text("", 32, TEXT, true);
        statusRow.addView(status);
        addWithTop(monitor, statusRow, 3);
        View divider = new View(this);
        divider.setBackgroundColor(BORDER);
        LinearLayout.LayoutParams rule = new LinearLayout.LayoutParams(-1, dp(1));
        rule.topMargin = dp(15);
        rule.bottomMargin = dp(12);
        monitor.addView(divider, rule);
        LinearLayout flows = row();
        monitor.addView(flows);
        reported = metric(flows, getString(R.string.reported_flow));
        setpoint = metric(flows, getString(R.string.setpoint));
        freshness = text("", 12, MUTED, false);
        addWithTop(monitor, freshness, 11);

        LinearLayout controls = column();
        controls.setPadding(0, dp(5), 0, 0);
        controlsColumn.addView(controls);
        TextView controlHeading = text(getString(R.string.run_controls), 15, TEXT, true);
        controlHeading.setPadding(dp(5), 0, 0, 0);
        controls.addView(controlHeading);
        LinearLayout actions = row();
        addWithTop(controls, actions, 10);
        startButton = glassButton(getString(R.string.start), GlassAppearance.Tone.START, MINT, this::startDialog);
        stopButton = glassButton(getString(R.string.stop), GlassAppearance.Tone.STOP, RED,
                () -> connection.act(message(R.string.stop), true, (pump, allowed) -> pump.stop(allowed)));
        addPair(actions, startButton, stopButton, 54);
        flowButton = glassButton(getString(R.string.set_flow), GlassAppearance.Tone.NEUTRAL, TEXT, this::flowDialog);
        addWithTop(controls, flowButton, 10);
        programPanel = card(controls, 10);
        stepTitle = text("", 14, MINT, true);
        programPanel.addView(stepTitle);
        countdown = text("", 22, TEXT, true);
        countdown.setFontFeatureSettings("tnum");
        addWithTop(programPanel, countdown, 5);
        progressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progressBar.setProgressTintList(ColorStateList.valueOf(MINT));
        progressBar.setMax(1000);
        addWithTop(programPanel, progressBar, 7);
        nextStep = text("", 13, MUTED, false);
        addWithTop(programPanel, nextStep, 5);
        feedback = text("", 13, MUTED, false);
        feedback.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        addWithTop(controls, feedback, 9);

        ruleHeader = row();
        ruleHeader.setGravity(Gravity.CENTER_VERTICAL);
        TextView heading = text(getString(R.string.auto_library), 17, TEXT, true);
        heading.setAccessibilityHeading(true);
        ruleHeader.addView(heading, new LinearLayout.LayoutParams(0, -2, 1));
        programButton = button("＋ " + getString(R.string.auto_new_short), BLUE_DARK, MINT, () -> openAutomations(null));
        programButton.setContentDescription(getString(R.string.auto_new));
        ruleHeader.addView(programButton, new LinearLayout.LayoutParams(-2, dp(46)));
        addWithTop(controlsColumn, ruleHeader, 12);
        homeRules = column();
        controlsColumn.addView(homeRules);
        LinearLayout utilities = row();
        addWithTop(controlsColumn, utilities, 12);
        moreButton = button(getString(R.string.device_functions), BLUE_DARK, TEXT, this::advancedDialog);
        addPair(utilities, moreButton, button(getString(R.string.command_log), BLUE_DARK, TEXT, this::logDialog), 48);

        View.OnLayoutChangeListener reflow = (view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            int width = viewport.getWidth();
            if (width <= 0) return;
            // Keep the same single column even when a tablet window overrides orientation.
            int contentWidth = Math.min(width, dp(570));
            FrameLayout.LayoutParams centered = (FrameLayout.LayoutParams) content.getLayoutParams();
            if (centered.width != contentWidth) {
                centered.width = contentWidth;
                content.setLayoutParams(centered);
            }
            glass.invalidateControls();
        };
        viewport.addOnLayoutChangeListener(reflow);
        scroll.addOnLayoutChangeListener(reflow);
    }

    private void render() {
        PumpConnection.Reading reading = connection.reading;
        boolean connected = connection.connected;
        boolean opening = connection.opening;
        boolean busy = connection.busy;
        boolean program = connection.program != null;
        boolean changing = busy && (!program || connection.progress.phase() != ProgramRunner.Phase.RUNNING);
        int keepOn = WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON;
        if (connected != ((getWindow().getAttributes().flags & keepOn) != 0)) {
            getWindow().setFlags(connected ? keepOn : 0, keepOn);
        }
        Reply current = reading.status;
        Mode mode = current == null ? null : current.mode;
        Reply config = reading.settings;
        boolean stopped = mode == Mode.STOPPED;
        indicator.setText("●");
        indicator.setTextColor(mode == Mode.RUNNING ? MINT : mode == Mode.FAULT ? RED
                : mode == Mode.STOPPING || (connected && mode == null) ? AMBER : MUTED);
        status.setText(opening ? getString(R.string.connecting) : !connected ? getString(R.string.disconnected)
                : changing ? getString(R.string.awaiting_confirmation) : mode != null ? mode.label.in(useEnglish)
                : getString(reading.statusIssue == null ? R.string.awaiting_status : R.string.unknown_status));
        reported.setText(flowText(current == null || changing ? -1 : current.flow));
        setpoint.setText(flowText(config == null ? -1 : config.flow));
        freshness.setText(current == null ? (connected ? getString(R.string.querying_status)
                : "USB RS-232C · 9600 8N" + connection.stopBits)
                : getString(R.string.last_status, time.format(new Date(reading.statusAt))));
        portLine.setText(connection.activePort == null ? getString(R.string.usb_adapter) : connection.activePort.label);
        connectButton.setText(connected ? R.string.connection_details : opening ? R.string.cancel_connection : R.string.connect_usb);
        connectButton.setEnabled(!busy);
        startButton.setEnabled(connected && stopped && !busy && config != null && validFlow(config.flow));
        stopButton.setEnabled(connected && !connection.stopping && (busy || !stopped));
        flowButton.setEnabled(connected && stopped && !busy);
        moreButton.setEnabled(connected && !busy);
        stopButton.setText(program ? R.string.program_stop : R.string.stop);
        startButton.setVisibility(program ? View.GONE : View.VISIBLE);
        ruleHeader.setVisibility(program ? View.GONE : View.VISIBLE);
        homeRules.setVisibility(program ? View.GONE : View.VISIBLE);
        if (automation != null) automation.updateStatus();
        programButton.setEnabled(!busy && !opening);
        enableRuleControls(homeRules, !busy && !opening);
        flowButton.setVisibility(program ? View.GONE : View.VISIBLE);
        if (program && programPanel.getVisibility() != View.VISIBLE)
            homeScroll.post(() -> stopButton.requestRectangleOnScreen(
                    new android.graphics.Rect(0, 0, stopButton.getWidth(), stopButton.getHeight()), true));
        programPanel.setVisibility(program ? View.VISIBLE : View.GONE);
        renderProgress();

        String notice = connection.notice == null ? null : connection.notice.in(useEnglish);
        boolean noticeError = connection.noticeError;
        String message = connection.pendingOperation == null ? null : connection.pendingOperation.in(useEnglish);
        boolean problem = false;
        if (message == null && connected && reading.statusIssue != null) {
            message = reading.statusIssue.in(useEnglish) + (noticeError && notice != null ? "\n" + notice : "");
            problem = true;
        } else if (message == null && mode == Mode.FAULT) {
            message = getString(R.string.pump_fault_prompt)
                    + (noticeError && notice != null ? "\n" + notice : "");
            problem = true;
        } else if (message == null && notice != null) {
            message = notice;
            problem = noticeError;
        } else if (message == null && connected && reading.settingsIssue != null) {
            message = getString(R.string.settings_read_failed, reading.settingsIssue.in(useEnglish));
            problem = true;
        }
        feedback.setVisibility(message == null ? View.GONE : View.VISIBLE);
        feedback.setTextColor(problem ? RED : MUTED);
        if (message != null && !message.contentEquals(feedback.getText())) feedback.setText(message);
    }

    private void renderProgress() {
        countdown.removeCallbacks(clockTick);
        PumpProgram plan = connection.program;
        if (plan == null) return;
        ProgramRunner.Progress progress = connection.progress;
        int index = progress.index();
        PumpProgram.Step step = plan.steps().get(index);
        stepTitle.setText(getString(R.string.program_step, index + 1, plan.steps().size(), flowText(step.flow())));
        boolean timing = !connection.stopping && progress.phase() == ProgramRunner.Phase.RUNNING;
        progressBar.setVisibility(timing ? View.VISIBLE : View.GONE);
        nextStep.setVisibility(connection.stopping ? View.GONE : View.VISIBLE);
        if (index + 1 == plan.steps().size()) nextStep.setText(R.string.program_final);
        else {
            PumpProgram.Step next = plan.steps().get(index + 1);
            nextStep.setText(getString(R.string.program_next, flowText(next.flow()), PumpProgram.duration(next.seconds())));
        }
        if (!timing) {
            countdown.setText(connection.stopping ? R.string.program_cancel :
                    progress.phase() == ProgramRunner.Phase.STOPPING ? R.string.program_stopping : R.string.program_preparing);
            return;
        }
        long left = Math.max(0, progress.deadline() - SystemClock.elapsedRealtime());
        countdown.setText(getString(R.string.program_time, PumpProgram.duration((left + 999) / 1000)));
        progressBar.setProgress(1000 - (int)(left / step.seconds()));
        if (left > 0 && countdown.isShown() && getWindow().getDecorView().getWindowVisibility() == View.VISIBLE)
            countdown.postDelayed(clockTick, (left - 1) % 1000 + 1);
    }

    private void enableRuleControls(android.view.ViewGroup group, boolean enabled) {
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child.isClickable()) child.setEnabled(enabled);
            if (child instanceof android.view.ViewGroup nested) enableRuleControls(nested, enabled);
        }
    }

    private void loadHomeRules() {
        homeRules.removeAllViews();
        try {
            List<AutomationStore.Rule> items = rules.all();
            FlowHistory.initialize(this, items);
            if (items.isEmpty()) {
                addWithTop(homeRules, text(getString(R.string.home_empty), 13, MUTED, false), 6);
            }
            for (AutomationStore.Rule item : items) {
                LinearLayout box = card(homeRules, 8);
                box.setPadding(dp(14), dp(6), dp(10), dp(12));
                LinearLayout nameLine = row();
                nameLine.setGravity(Gravity.CENTER_VERTICAL);
                TextView name = text(item.name(), 17, TEXT, true);
                name.setMaxLines(2);
                name.setEllipsize(android.text.TextUtils.TruncateAt.END);
                nameLine.addView(name, new LinearLayout.LayoutParams(0,-2,1));
                Button options = button("•••", CARD, MUTED, () -> ruleOptions(item));
                options.setContentDescription(item.name() + " · " + getString(R.string.auto_options));
                nameLine.addView(options, new LinearLayout.LayoutParams(dp(52), dp(46)));
                box.addView(nameLine);
                String trigger = getString(item.attach() ? R.string.auto_trigger_running : R.string.auto_trigger_stopped);
                String summary = getString(R.string.auto_summary, trigger, item.plan().steps().size(),
                        PumpProgram.duration(item.plan().totalSeconds()));
                box.addView(text(summary, 13, MUTED, false));
                LinearLayout commands = row();
                Button edit = button(getString(R.string.auto_rename_edit), BLUE_DARK, TEXT, () -> openAutomations(item));
                Button review = button(getString(R.string.auto_review), 0xff19443f, MINT, () -> prepareReview(item));
                review.setContentDescription(item.name() + " · " + getString(R.string.auto_review));
                addPair(commands, edit, review, 48);
                addWithTop(box, commands, 10);
                box.setOnClickListener(v -> prepareReview(item));
            }
        } catch (IllegalStateException | ClassCastException e) {
            homeRules.removeAllViews();
            homeRules.addView(text(getString(R.string.auto_error), 14, AMBER, false));
        }
    }

    private void ruleOptions(AutomationStore.Rule item) {
        new AlertDialog.Builder(this).setTitle(item.name())
                .setItems(new String[]{getString(R.string.auto_rename_edit), getString(R.string.auto_delete)}, (d,index) -> {
                    if (index == 0) openAutomations(item);
                    else confirm(R.string.auto_delete, getString(R.string.auto_delete_rule,item.name()), R.string.auto_delete, () -> {
                        try { rules.delete(item.id()); loadHomeRules(); }
                        catch (IllegalStateException e) {
                            android.widget.Toast.makeText(this, R.string.auto_error, android.widget.Toast.LENGTH_LONG).show();
                        }
                    });
                }).show();
    }

    private void openAutomations(AutomationStore.Rule edit) {
        if (automation != null) automation.close();
        automation = new AutomationScreen(this, connection, saved -> {
            loadHomeRules();
            render();
            homeRules.post(() -> {
                if (homeRules.getChildCount() > 0) {
                    View first = homeRules.getChildAt(0);
                    first.requestRectangleOnScreen(new android.graphics.Rect(0,0,first.getWidth(),first.getHeight()), true);
                }
            });
        });
        automation.open(edit);
    }

    private void prepareReview(AutomationStore.Rule rule) {
        if (connection.busy || connection.opening) return;
        if (!connection.canRun(rule.attach())) {
            reviewProgram(rule.plan(), rule);
            return;
        }
        PumpProgram plan = rule.plan();
        if (rule.attach()) {
            int flow = connection.reading.settings.flow;
            var steps = new java.util.ArrayList<>(plan.steps());
            steps.set(0, new PumpProgram.Step(flow, steps.get(0).seconds()));
            plan = new PumpProgram(steps);
        }
        if (checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
                && !getPreferences(MODE_PRIVATE).getBoolean("askedNotifications", false)) {
            pendingReview = plan;
            pendingRule = rule;
            getPreferences(MODE_PRIVATE).edit().putBoolean("askedNotifications", true).apply();
            requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 41);
        } else reviewProgram(plan, rule);
    }

    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(request, permissions, results);
        if (request == 41 && pendingReview != null) {
            PumpProgram plan = pendingReview;
            pendingReview = null;
            reviewProgram(plan, pendingRule);
            pendingRule = null;
        }
    }

    private void reviewProgram(PumpProgram plan, AutomationStore.Rule rule) {
        boolean attach = rule.attach();
        boolean ready = connection.canRun(attach) && (!attach ||
                plan.steps().get(0).flow() == connection.reading.settings.flow);
        StringBuilder body = new StringBuilder(rule.name()).append("\n\n");
        if (attach) body.append(getString(R.string.program_attach_hint)).append("\n\n");
        for (int i = 0; i < plan.steps().size(); i++) {
            PumpProgram.Step step = plan.steps().get(i);
            String flow = attach && i == 0 && !ready ? getString(R.string.auto_keep) : flowText(step.flow()) + " mL/min";
            body.append(i + 1).append("    ").append(flow).append("    ")
                    .append(PumpProgram.duration(step.seconds())).append('\n');
        }
        body.append('\n').append(getString(R.string.program_summary, PumpProgram.duration(plan.totalSeconds())))
                .append("\n\n").append(getString(R.string.program_safety));
        if (ready && !getSystemService(android.app.NotificationManager.class).areNotificationsEnabled())
            body.append("\n\n").append(getString(R.string.program_no_notify));
        if (!ready) body.append("\n\n").append(getString(attach ? R.string.auto_running_first : R.string.auto_stop_first));
        AlertDialog.Builder dialog = new AlertDialog.Builder(this).setTitle(R.string.program_review).setMessage(body)
                .setNegativeButton(R.string.cancel, null)
                .setNeutralButton(R.string.program_edit, (d, w) -> openAutomations(rule));
        if (ready) dialog.setPositiveButton(attach ? R.string.program_arm : R.string.program_start,
                (d, w) -> connection.launch(plan, attach));
        dialog.show();
    }

    private void connectionDialog() {
        if (connection.opening) {
            connection.disconnect(message(R.string.connection_cancelled), false);
            return;
        }
        if (connection.connected) {
            new AlertDialog.Builder(this).setTitle(R.string.connection_details)
                    .setMessage(getString(R.string.serial_details, connection.activePort.label, connection.stopBits))
                    .setNegativeButton(R.string.close, null)
                    .setNeutralButton(R.string.refresh_status, (dialog, which) -> connection.refresh())
                    .setPositiveButton(R.string.disconnect_usb,
                            (dialog, which) -> connection.disconnect(message(R.string.connection_closed), false)).show();
            return;
        }
        List<PumpUsb.Port> ports = connection.ports();
        String[] labels = new String[ports.size()];
        for (int i = 0; i < ports.size(); i++) labels[i] = ports.get(i).label;
        AlertDialog.Builder dialog = new AlertDialog.Builder(this).setTitle(R.string.usb_serial)
                .setNegativeButton(R.string.close, null)
                .setNeutralButton(R.string.serial_setup, (d, w) -> serialConfig());
        if (ports.isEmpty()) {
            String detail = getString(connection.hasUsbDevice() ? R.string.unsupported_usb : R.string.no_usb);
            dialog.setMessage(detail + "\n" + getString(R.string.serial_summary, connection.stopBits))
                    .setPositiveButton(R.string.scan_again, (d, w) -> connectionDialog());
        } else {
            dialog.setItems(labels, (d, index) -> connection.connect(ports.get(index)));
        }
        dialog.show();
    }

    private void serialConfig() {
        new AlertDialog.Builder(this).setTitle(R.string.serial_configuration)
                .setSingleChoiceItems(new String[]{getString(R.string.two_stop_bits), getString(R.string.one_stop_bit)},
                        connection.stopBits == 2 ? 0 : 1,
                        (dialog, which) -> {
                            connection.stopBits = which == 0 ? 2 : 1;
                            getPreferences(MODE_PRIVATE).edit().putInt("stopBits", connection.stopBits).apply();
                            render();
                            dialog.dismiss();
                        }).setNegativeButton(R.string.back, null).show();
    }

    private void startDialog() {
        PumpConnection.Reading reading = connection.reading;
        if (reading.settings == null) return;
        int flow = reading.settings.flow;
        confirm(R.string.start_pump, getString(R.string.start_confirmation, flowText(flow)), R.string.start,
                () -> connection.act(message(R.string.start), false, (pump, allowed) -> pump.start(flow, allowed)));
    }

    private void flowDialog() {
        PumpConnection.Reading reading = connection.reading;
        LinearLayout fields = column();
        fields.setPadding(dp(22), dp(8), dp(22), 0);
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        input.setHint("0.010–2.000 mL/min");
        if (reading.settings != null && validFlow(reading.settings.flow)) input.setText(flowText(reading.settings.flow));
        input.setSelectAllOnFocus(true);
        fields.addView(input);
        StepSheet.addFlowChoices(this, fields, input);
        ScrollView wrapper = new ScrollView(this);
        wrapper.addView(fields);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(R.string.flow_dialog)
                .setView(wrapper).setNegativeButton(R.string.cancel, null).setPositiveButton(R.string.write, null).create();
        dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            int flow;
            try {
                flow = PumpProgram.parseFlow(input.getText().toString());
            } catch (IllegalArgumentException e) {
                input.setError(getString(R.string.flow_validation));
                return;
            }
            dialog.dismiss();
            int target = flow;
            connection.act(message(R.string.set_flow_to, flowText(target)), false, (pump, allowed) -> {
                PumpText result = pump.setFlow(target, allowed);
                if (!result.warning()) FlowHistory.record(getApplicationContext(), target);
                return result;
            });
        });
    }

    private void advancedDialog() {
        PumpConnection.Reading reading = connection.reading;
        Mode mode = reading.status == null ? null : reading.status.mode;
        boolean stopped = mode == Mode.STOPPED;
        String quick = reading.settings == null ? getString(R.string.unknown) : switch (reading.settings.detail) {
            case "1" -> getString(R.string.off);
            case "2" -> getString(R.string.on);
            default -> getString(R.string.mode_code, reading.settings.detail);
        };
        String count = reading.cycles == null ? getString(R.string.not_read)
                : getString(R.string.count_with_unit, Long.parseLong(reading.cycles));
        LinearLayout options = column();
        options.setPadding(dp(22), dp(4), dp(22), dp(12));
        options.addView(text(getString(R.string.advanced_readout, quick, count), 14, MUTED, false));
        options.addView(text(getString(R.string.stop_before_writing), 13, MUTED, false));
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(R.string.device_functions)
                .setNegativeButton(R.string.close, null).create();
        addOption(options, dialog, R.string.read_settings, true, connection::refresh);
        addOption(options, dialog, R.string.read_cycles, true,
                () -> connection.act(message(R.string.read_cycles), false, (pump, allowed) -> pump.readCycles()));
        addOption(options, dialog, R.string.set_quick_return, stopped,
                () -> choose(R.string.quick_return, () -> quickReturn(false), () -> quickReturn(true)));
        addOption(options, dialog, R.string.set_error_output, stopped, () -> choose(R.string.error_output,
                () -> errorOutput(false), () -> errorOutput(true)));
        addOption(options, dialog, R.string.clear_fault, mode == Mode.FAULT || stopped || reading.statusFault,
                () -> confirm(R.string.clear_fault, getString(R.string.clear_fault_confirm), R.string.confirm_clear,
                        () -> connection.act(message(R.string.clear_fault), false, (pump, allowed) -> pump.resetError(allowed))));
        addOption(options, dialog, R.string.reset_cycles, stopped,
                () -> confirm(R.string.reset_cycles, getString(R.string.reset_cycles_confirm), R.string.confirm_reset,
                        () -> connection.act(message(R.string.reset_cycles), false, (pump, allowed) -> pump.resetCycles(allowed))));
        ScrollView scroll = new ScrollView(this);
        scroll.addView(options);
        dialog.setView(scroll);
        dialog.show();
    }

    private void quickReturn(boolean on) {
        connection.act(message(on ? R.string.quick_on : R.string.quick_off), false, (pump, allowed) -> pump.quickReturn(on, allowed));
    }

    private void errorOutput(boolean on) {
        int label = on ? R.string.error_on : R.string.error_off;
        confirm(label, getString(on ? R.string.error_on_description : R.string.error_off_description), R.string.confirm,
                () -> connection.act(message(label), false, (pump, allowed) -> pump.errorOutput(on, allowed)));
    }

    private void choose(int title, Runnable off, Runnable on) {
        new AlertDialog.Builder(this).setTitle(title).setItems(new String[]{getString(R.string.off), getString(R.string.on)},
                (dialog, which) -> (which == 0 ? off : on).run()).setNegativeButton(R.string.cancel, null).show();
    }

    private void confirm(int title, String message, int positive, Runnable action) {
        new AlertDialog.Builder(this).setTitle(title).setMessage(message).setNegativeButton(R.string.cancel, null)
                .setPositiveButton(positive, (dialog, which) -> action.run()).show();
    }

    private void logDialog() {
        String history = connection.log.read(useEnglish);
        String preview = history;
        if (history.length() > 14000) {
            int boundary = history.indexOf('\n', history.length() - 14000);
            preview = boundary >= 0 ? history.substring(boundary + 1) : history;
        }
        TextView lines = text(preview.isEmpty() ? getString(R.string.no_logs) : preview, 12, TEXT, false);
        lines.setTypeface(Typeface.MONOSPACE);
        lines.setTextIsSelectable(true);
        lines.setPadding(dp(16), dp(8), dp(16), dp(8));
        ScrollView scroll = new ScrollView(this);
        scroll.addView(lines);
        new AlertDialog.Builder(this).setTitle(R.string.log_title).setView(scroll)
                .setNegativeButton(R.string.close, null).setNeutralButton(R.string.refresh, (dialog, which) -> logDialog())
                .setPositiveButton(R.string.copy_log, (dialog, which) -> {
                    ClipboardManager clipboard = getSystemService(ClipboardManager.class);
                    clipboard.setPrimaryClip(ClipData.newPlainText(getString(R.string.app_name), history));
                }).show();
        scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
    }

    private int dp(float size) { return Math.round(size * getResources().getDisplayMetrics().density); }

    private LinearLayout row() { return new LinearLayout(this); }
    private LinearLayout column() {
        LinearLayout group = new LinearLayout(this);
        group.setOrientation(LinearLayout.VERTICAL);
        return group;
    }

    private TextView text(String value, int size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }

    private GradientDrawable shape(int color, int stroke, int roundness) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(dp(roundness));
        if (stroke != 0) bg.setStroke(dp(1), stroke);
        return bg;
    }

    private Button button(String label, int color, int foreground, Runnable click) {
        Button button = new Button(this);
        button.setText(label);
        button.setAllCaps(false);
        button.setTextSize(14);
        button.setTextColor(new ColorStateList(new int[][]{{-android.R.attr.state_enabled}, {}},
                new int[]{DISABLED, foreground}));
        button.setStateListAnimator(null);
        button.setMinHeight(0);
        button.setMinimumHeight(dp(42));
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setPadding(dp(13), 0, dp(13), 0);
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x24ffffff), shape(color, 0, 16), null));
        button.setOnClickListener(view -> click.run());
        return button;
    }

    private Button glassButton(String label, GlassAppearance.Tone tone, int foreground, Runnable click) {
        Button button = button(label, tone.flatColor, foreground, click);
        button.setTextSize(15);
        button.setPadding(dp(21), 0, dp(21), 0);
        button.setMinimumHeight(dp(50));
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x20e7f5ff),
                glass.button(button, tone), shape(0xffffffff, 0, 100)));
        return button;
    }

    private void addWithTop(LinearLayout parent, View child, int gap) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(gap);
        parent.addView(child, lp);
    }

    private LinearLayout card(LinearLayout parent, int gap) {
        LinearLayout card = column();
        card.setPadding(dp(19), dp(18), dp(19), dp(18));
        card.setBackground(shape(CARD, BORDER, 24));
        addWithTop(parent, card, gap);
        return card;
    }

    private TextView metric(LinearLayout group, String label) {
        LinearLayout block = column();
        group.addView(block, new LinearLayout.LayoutParams(0, -2, 1));
        block.addView(text(label, 13, MUTED, false));
        TextView value = text("—", 35, TEXT, true);
        value.setFontFeatureSettings("tnum");
        block.addView(value);
        block.addView(text("mL/min", 12, MUTED, false));
        return value;
    }

    private void addPair(LinearLayout parent, Button left, Button right, int height) {
        LinearLayout.LayoutParams first = new LinearLayout.LayoutParams(0, dp(height), 1);
        first.setMarginEnd(dp(8));
        parent.addView(left, first);
        parent.addView(right, new LinearLayout.LayoutParams(0, dp(height), 1));
    }

    private void addOption(LinearLayout parent, AlertDialog dialog, int label, boolean allowed, Runnable action) {
        Button button = button(getString(label), BLUE_DARK, TEXT, () -> { dialog.dismiss(); action.run(); });
        button.setEnabled(allowed);
        addWithTop(parent, button, 7);
    }
}
