package local.deskbuddies;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.TimePickerDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.CheckBox;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import org.json.JSONObject;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Calendar;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Locale;

public final class MainActivity extends Activity {
    private static final int BG = 0xff101c24, PANEL = 0xff1c2b35, FG = 0xffe7f0f1, MUTED = 0xff9dafb8;
    private static final int[] ACCENTS = {0xff88dfc5, 0xffb6c6fb, 0xffefc790, 0xffe6b8d8};
    private AppState app;
    private TextView clock, summary, name, status, task, message, emotion, connection, focusLabel;
    private LinearLayout roster;
    private HorizontalScrollView strip;
    private FaceView face;
    private Button auto, nightButton, sessionButton;
    private String pinned, rosterSignature = "";
    private NightMode nightMode;
    private View nightCover;
    private boolean nightSettingsOpen;
    private Boolean appliedNight, appliedBlack;
    private static final class EnvironmentGroup {
        final String id;
        final List<AgentStore.Agent> agents = new ArrayList<>();
        EnvironmentGroup(String id) { this.id = id; }
    }
    private final Handler handler = new Handler();
    private final Runnable tick = new Runnable() {
        @Override public void run() { applyBrightness(); app.pruneExpired(); render(); handler.postDelayed(this, 1000); }
    };

    @Override public void onCreate(Bundle bundle) {
        super.onCreate(bundle);
        app = AppState.get(this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN
            | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        android.content.SharedPreferences prefs = getPreferences(MODE_PRIVATE);
        nightMode = new NightMode(prefs.getBoolean("night_schedule", false),
            prefs.getInt("night_dim_minute", 19 * 60), prefs.getInt("night_brighten_minute", 8 * 60 + 30),
            prefs.getBoolean("night_black_screen", true), prefs.getBoolean("night", false));
        buildUi(); applyBrightness();
        Intent service = new Intent(this, CompanionService.class);
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(service); else startService(service);
    }
    @Override protected void onResume() { super.onResume(); handler.removeCallbacks(tick); handler.post(tick); }
    @Override protected void onPause() { handler.removeCallbacks(tick); super.onPause(); }

    private int dp(float v) { return (int) (v * getResources().getDisplayMetrics().density + .5f); }
    private TextView text(String value, float size, int color) {
        TextView t = new TextView(this); t.setText(value); t.setTextSize(size); t.setTextColor(color);
        if (Build.VERSION.SDK_INT >= 21) t.setFontFeatureSettings("tnum"); return t;
    }
    private GradientDrawable background(int color, int stroke) {
        GradientDrawable d = new GradientDrawable(); d.setColor(color); d.setCornerRadius(dp(12));
        if (stroke != 0) d.setStroke(dp(1), stroke); return d;
    }
    private Button button(String title, View.OnClickListener action) {
        Button b = new Button(this); b.setText(title); b.setTextSize(12); b.setAllCaps(false);
        b.setTextColor(FG); b.setBackgroundDrawable(background(PANEL, 0)); b.setPadding(dp(12), 0, dp(12), 0);
        b.setMinWidth(0); b.setMinimumWidth(0); b.setMinHeight(dp(44)); b.setMinimumHeight(dp(44)); b.setOnClickListener(action);
        return b;
    }
    private void addAction(LinearLayout row, Button b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, dp(44)); p.leftMargin = dp(8); row.addView(b, p);
    }

    private void buildUi() {
        FrameLayout screen = new FrameLayout(this); setContentView(screen);
        LinearLayout root = new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG); root.setPadding(dp(20), dp(10), dp(20), dp(12));
        screen.addView(root, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout header = new LinearLayout(this); header.setGravity(Gravity.CENTER_VERTICAL);
        TextView brand = text("DESK BUDDIES", 13, MUTED); if (Build.VERSION.SDK_INT >= 21) brand.setLetterSpacing(.10f);
        header.addView(brand, new LinearLayout.LayoutParams(0, -2, 1));
        clock = text("", 21, FG); header.addView(clock);
        addAction(header, button("通知", v -> showNotificationSettings()));
        nightButton = button("调暗", v -> {
            nightMode.toggle(minuteOfDay(), SystemClock.elapsedRealtime());
            getPreferences(MODE_PRIVATE).edit().putBoolean("night", nightMode.manualNight()).apply();
            applyBrightness();
        });
        nightButton.setOnLongClickListener(v -> { showNightSettings(); return true; }); addAction(header, nightButton);
        addAction(header, button("连接与管理", v -> showManagement()));
        root.addView(header, new LinearLayout.LayoutParams(-1, dp(44)));

        LinearLayout info = new LinearLayout(this); info.setGravity(Gravity.CENTER_VERTICAL);
        summary = text("等待 AI 伙伴连接", 12, MUTED); info.addView(summary, new LinearLayout.LayoutParams(0, dp(28), 1));
        sessionButton = button("聊天 0", v -> showSessions());
        LinearLayout.LayoutParams sessionsParams = new LinearLayout.LayoutParams(-2, dp(40)); sessionsParams.rightMargin = dp(10);
        info.addView(sessionButton, sessionsParams);
        TextView awake = text("● 屏幕常亮", 11, 0xff88dfc5); info.addView(awake); root.addView(info);

        LinearLayout center = new LinearLayout(this); center.setGravity(Gravity.CENTER_VERTICAL);
        face = new FaceView(this); center.addView(face, new LinearLayout.LayoutParams(dp(205), -1));
        ScrollView scroll = new ScrollView(this); scroll.setFillViewport(true);
        LinearLayout detail = new LinearLayout(this); detail.setOrientation(LinearLayout.VERTICAL); detail.setGravity(Gravity.CENTER_VERTICAL);
        detail.setPadding(dp(12), dp(4), dp(8), dp(4));
        LinearLayout title = new LinearLayout(this); title.setGravity(Gravity.CENTER_VERTICAL);
        name = text("伙伴已就位", 26, FG); name.setMaxLines(2); name.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        title.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        status = text("待机", 12, BG); status.setPadding(dp(10), dp(5), dp(10), dp(5)); title.addView(status);
        detail.addView(title);
        task = text("", 13, MUTED); LinearLayout.LayoutParams taskParams = new LinearLayout.LayoutParams(-1, -2); taskParams.topMargin = dp(8); detail.addView(task, taskParams);
        message = text("", 18, FG); message.setLineSpacing(dp(3), 1); LinearLayout.LayoutParams messageParams = new LinearLayout.LayoutParams(-1, -2); messageParams.topMargin = dp(10); detail.addView(message, messageParams);
        emotion = text("", 11, MUTED); LinearLayout.LayoutParams emotionParams = new LinearLayout.LayoutParams(-1, -2); emotionParams.topMargin = dp(10); detail.addView(emotion, emotionParams);
        scroll.addView(detail); center.addView(scroll, new LinearLayout.LayoutParams(0, -1, 1));
        root.addView(center, new LinearLayout.LayoutParams(-1, 0, 1));

        strip = new HorizontalScrollView(this); strip.setHorizontalScrollBarEnabled(false);
        roster = new LinearLayout(this); strip.addView(roster); root.addView(strip, new LinearLayout.LayoutParams(-1, dp(64)));
        LinearLayout footer = new LinearLayout(this); footer.setGravity(Gravity.CENTER_VERTICAL);
        connection = text("", 11, MUTED); footer.addView(connection, new LinearLayout.LayoutParams(0, -2, 1));
        focusLabel = text("", 11, MUTED); footer.addView(focusLabel);
        auto = button("自动聚焦", v -> { pinned = null; render(); }); addAction(footer, auto);
        root.addView(footer, new LinearLayout.LayoutParams(-1, dp(44)));
        nightCover = new View(this); nightCover.setBackgroundColor(Color.BLACK);
        nightCover.setContentDescription("夜间黑屏，点击临时唤亮 30 秒");
        nightCover.setOnClickListener(v -> {
            nightMode.preview(SystemClock.elapsedRealtime()); applyBrightness();
            Toast.makeText(this, "临时唤亮 30 秒；长按调暗按钮可设置时间", Toast.LENGTH_SHORT).show();
        });
        nightCover.setVisibility(View.GONE); screen.addView(nightCover, new FrameLayout.LayoutParams(-1, -1));
    }

    private int minuteOfDay() {
        Calendar now = Calendar.getInstance();
        return now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);
    }

    private void applyBrightness() {
        boolean night = nightMode.isNight(minuteOfDay(), SystemClock.elapsedRealtime()) && !nightSettingsOpen;
        boolean black = night && nightMode.enabled && nightMode.blackScreen;
        if (appliedNight != null && appliedNight == night && appliedBlack == black) return;
        appliedNight = night; appliedBlack = black;
        WindowManager.LayoutParams p = getWindow().getAttributes();
        p.screenBrightness = night ? (black ? 0f : .07f) : -1f;
        p.buttonBrightness = night ? 0f : -1f;
        getWindow().setAttributes(p);
        if (black) getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        nightCover.setVisibility(black ? View.VISIBLE : View.GONE);
        nightButton.setText(night ? "恢复亮度" : "调暗");
    }

    private String timeLabel(int minute) {
        return String.format(Locale.ROOT, "%02d:%02d", minute / 60, minute % 60);
    }

    private void showNightSettings() {
        nightSettingsOpen = true; applyBrightness();
        final int[] times = {nightMode.dimMinute, nightMode.brightenMinute};
        LinearLayout layout = new LinearLayout(this); layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(dp(20), dp(8), dp(20), dp(8));
        CheckBox enabled = new CheckBox(this); enabled.setText("启用每日定时调暗"); enabled.setChecked(nightMode.enabled);
        layout.addView(enabled);
        Button dim = button("调暗时间：" + timeLabel(times[0]), v -> { });
        Button brighten = button("恢复时间：" + timeLabel(times[1]), v -> { });
        dim.setOnClickListener(v -> {
            TimePickerDialog picker = new TimePickerDialog(this, (view, hour, minute) -> {
                times[0] = hour * 60 + minute; dim.setText("调暗时间：" + timeLabel(times[0]));
            }, times[0] / 60, times[0] % 60, true);
            picker.setTitle("调暗时间"); picker.show();
        });
        brighten.setOnClickListener(v -> {
            TimePickerDialog picker = new TimePickerDialog(this, (view, hour, minute) -> {
                times[1] = hour * 60 + minute; brighten.setText("恢复时间：" + timeLabel(times[1]));
            }, times[1] / 60, times[1] % 60, true);
            picker.setTitle("恢复时间"); picker.show();
        });
        layout.addView(dim, new LinearLayout.LayoutParams(-1, dp(48)));
        LinearLayout.LayoutParams gap = new LinearLayout.LayoutParams(-1, dp(48)); gap.topMargin = dp(8);
        layout.addView(brighten, gap);
        CheckBox black = new CheckBox(this); black.setText("夜间全黑显示（最低亮度）"); black.setChecked(nightMode.blackScreen);
        layout.addView(black);
        layout.addView(text("按手机本地时间每天重复，可跨午夜。仅在本应用前台运行时生效。\n黑屏时点击可唤亮 30 秒；不会锁屏，也不会因 AI 消息自动亮屏。\n关闭全黑显示后保留低亮度界面。普通应用不能保证完全关闭 LCD 背光。\n手动调暗或恢复持续到下次定时切换，日间恢复系统亮度。", 13, MUTED));
        ScrollView scroll = new ScrollView(this); scroll.addView(layout);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("定时夜间模式").setView(scroll)
            .setPositiveButton("保存", null).setNegativeButton("取消", null).create();
        dialog.setOnDismissListener(d -> { nightSettingsOpen = false; applyBrightness(); });
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (times[0] == times[1]) {
                Toast.makeText(this, "调暗时间和恢复时间不能相同", Toast.LENGTH_SHORT).show(); return;
            }
            boolean saved = getPreferences(MODE_PRIVATE).edit().putBoolean("night_schedule", enabled.isChecked())
                .putInt("night_dim_minute", times[0]).putInt("night_brighten_minute", times[1])
                .putBoolean("night_black_screen", black.isChecked()).commit();
            if (!saved) { Toast.makeText(this, "无法保存，请重试", Toast.LENGTH_SHORT).show(); return; }
            nightMode = new NightMode(enabled.isChecked(), times[0], times[1], black.isChecked(), nightMode.manualNight());
            dialog.dismiss();
        });
    }
    private int color(String id) { return ACCENTS[(id.hashCode() & 0x7fffffff) % ACCENTS.length]; }
    public static String stateLabel(String s) {
        switch (s) {
            case "working": return "工作中"; case "waiting": return "等你回应";
            case "done": return "本轮结束"; case "error": return "遇到问题";
            case "interrupted": return "已中断"; case "ended": return "会话已结束";
            case "offline": return "暂无更新"; default: return "待机";
        }
    }
    private String moodLabel(String s) {
        switch (s) {
            case "focused": return "专注"; case "curious": return "好奇"; case "happy": return "开心";
            case "confused": return "困惑"; case "sleepy": return "放松"; default: return "平静";
        }
    }
    private int focusPriority(String state) {
        switch (state) {
            case "waiting": return 5; case "error": return 4; case "working": return 3;
            case "done": return 2; case "interrupted": case "idle": return 1; default: return 0;
        }
    }
    private AgentStore.Agent groupFocus(EnvironmentGroup group, long now) {
        AgentStore.Agent best = null;
        for (AgentStore.Agent candidate : group.agents) {
            if (best == null || focusPriority(candidate.effectiveState(now)) > focusPriority(best.effectiveState(now))
                    || (focusPriority(candidate.effectiveState(now)) == focusPriority(best.effectiveState(now))
                        && candidate.updatedAt > best.updatedAt)) best = candidate;
        }
        return best;
    }
    private void render() {
        long now = System.currentTimeMillis(); List<AgentStore.Agent> all = app.store.snapshot();
        Map<String, EnvironmentGroup> groups = new LinkedHashMap<>();
        for (AgentStore.Agent a : all) {
            EnvironmentGroup group = groups.get(a.environmentId);
            if (group == null) { group = new EnvironmentGroup(a.environmentId); groups.put(a.environmentId, group); }
            group.agents.add(a);
        }
        clock.setText(new SimpleDateFormat("HH:mm  E", Locale.SIMPLIFIED_CHINESE).format(new Date(now)));
        AgentStore.Agent selected = pinned == null ? app.store.focus(now) : app.store.get(pinned);
        if (selected == null && pinned != null) { pinned = null; selected = app.store.focus(now); }
        int waiting = 0, working = 0, errors = 0, online = 0;
        StringBuilder signature = new StringBuilder(String.valueOf(app.revision));
        for (AgentStore.Agent a : all) {
            String s = a.effectiveState(now);
            if (s.equals("waiting")) waiting++; if (s.equals("working")) working++; if (s.equals("error")) errors++; if (!s.equals("offline")) online++;
            signature.append(a.id).append(s).append(a.environmentId).append(app.environmentName(a));
        }
        summary.setText(all.isEmpty() ? "等待 AI 伙伴连接" : online + " / " + all.size() + " 位在线  ·  " + working + " 位工作中" + (waiting > 0 ? "  ·  " + waiting + " 位等你" : ""));
        sessionButton.setText("活跃 " + (working + waiting + errors));
        sessionButton.setEnabled(working + waiting + errors > 0);
        strip.setVisibility(groups.size() > 1 ? View.VISIBLE : View.GONE);
        if (selected == null) {
            name.setText("伙伴已就位"); status.setText("待机"); task.setText("让 AI 在桌面上陪你工作");
            message.setText("点击「连接与管理」接入你的第一个 AI 伙伴。 ");
            emotion.setText("支持多个 AI · 所有界面与接收服务均在手机运行");
            status.setBackgroundDrawable(background(ACCENTS[0], 0)); face.show("neutral", ACCENTS[0]);
        } else {
            String s = selected.effectiveState(now); int c = color(selected.id);
            name.setText(selected.name); status.setText(stateLabel(s)); status.setBackgroundDrawable(background(c, 0));
            task.setText(selected.task.isEmpty() ? "随时准备开始" : selected.task);
            message.setText(s.equals("offline") ? "暂时没有收到新的状态，保留上次任务供你查看。" : selected.message.isEmpty() ? "我在这里。" : selected.message);
            emotion.setText(app.environmentName(selected) + "  ·  " + (s.equals("offline") ? "离线" : moodLabel(selected.emotion)));
            face.show(s.equals("offline") ? "sleepy" : selected.emotion, c);
        }
        auto.setVisibility(pinned == null ? View.GONE : View.VISIBLE);
        focusLabel.setText(pinned == null ? "自动聚焦 · 等你回应优先" : "手动查看");
        String ip = AppState.address();
        connection.setText(!app.listening ? app.serverStatus : ip == null ? "未连接 Wi-Fi · 点击「连接」" : ip + ":" + AppState.PORT + " · 常亮");
        signature.append(selected == null ? "" : selected.id);
        if (!signature.toString().equals(rosterSignature)) {
            rosterSignature = signature.toString(); roster.removeAllViews();
            if (groups.isEmpty()) {
                TextView empty = text("AI 连接后会出现在这里，各自保留身份与任务。", 12, MUTED); empty.setGravity(Gravity.CENTER_VERTICAL);
                roster.addView(empty, new LinearLayout.LayoutParams(-2, dp(56)));
            }
            for (EnvironmentGroup group : groups.values()) {
                AgentStore.Agent representative = groupFocus(group, now);
                int waitingInGroup = 0, workingInGroup = 0;
                for (AgentStore.Agent session : group.agents) {
                    String state = session.effectiveState(now);
                    if (state.equals("waiting")) waitingInGroup++;
                    if (state.equals("working")) workingInGroup++;
                }
                String detail = group.agents.size() + " 个聊天";
                if (waitingInGroup > 0) detail += " · " + waitingInGroup + " 等你";
                else if (workingInGroup > 0) detail += " · " + workingInGroup + " 工作";
                Button b = button(app.environmentName(representative) + "\n" + detail,
                    v -> { pinned = representative.id; render(); });
                b.setTextSize(12); b.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
                boolean active = selected != null && selected.environmentId.equals(group.id);
                b.setBackgroundDrawable(background(active ? 0xff264038 : PANEL, active ? color(group.id) : 0));
                b.setOnLongClickListener(v -> { renameEnvironment(representative); return true; });
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(190), dp(56)); p.rightMargin = dp(8); roster.addView(b, p);
            }
        }
    }

    private void showNotificationSettings() {
        final String[] types = {"需要回应", "本轮结束", "遇到问题"};
        final String[] states = {"waiting", "done", "error"};
        new AlertDialog.Builder(this).setTitle("伙伴提醒 · 选择类型")
            .setItems(types, (dialog, which) -> showNotificationMode(states[which], types[which]))
            .setNegativeButton("关闭", null).show();
    }

    private void showNotificationMode(String state, String title) {
        final String[] choices = {"静音通知", "声音", "震动", "声音和震动"};
        new AlertDialog.Builder(this).setTitle(title)
            .setSingleChoiceItems(choices, BuddyNotifications.mode(this, state), (dialog, which) -> {
                BuddyNotifications.setMode(this, state, which);
                if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                        != android.content.pm.PackageManager.PERMISSION_GRANTED)
                    requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 19);
                dialog.dismiss();
            })
            .setNeutralButton("说明", (dialog, which) -> new AlertDialog.Builder(this).setTitle("伙伴提醒")
                .setMessage("需要回应、本轮结束或出现问题时分别提醒。系统勿扰模式及系统通知设置可能影响声音和震动。")
                .setPositiveButton("知道了", null).show())
            .setNegativeButton("关闭", null).show();
    }

    private void showManagement() {
        final String[] options = {"接入 AI：地址与配对密钥", "管理伙伴与环境名称", "通知设置", "定时夜间模式", "使用说明"};
        new AlertDialog.Builder(this).setTitle("连接与管理").setItems(options, (dialog, which) -> {
            if (which == 0) showConnection();
            else if (which == 1) showAgents();
            else if (which == 2) showNotificationSettings();
            else if (which == 3) showNightSettings();
            else new AlertDialog.Builder(this).setTitle("使用说明")
                .setMessage("1. 将手机和 AI 设备连接到同一可信局域网。\n2. 在接入页面复制地址和配对密钥，按接入包为 Codex、Claude Code 或 Hermes 配置钩子。\n3. 钩子上报工作、等待及结束等状态；MCP 是可选的主动控制方式。\n4. 主页横条按运行环境分组；点「活跃」查看并行聊天，长按环境条可改名。\n\n具体可用事件取决于客户端版本和配置。常亮仅在本应用可见时生效。")
                .setPositiveButton("知道了", null).show();
        }).setNegativeButton("关闭", null).show();
    }

    private void showAgents() {
        final List<AgentStore.Agent> agents = app.store.snapshot();
        if (agents.isEmpty()) {
            new AlertDialog.Builder(this).setTitle("伙伴管理").setMessage("还没有伙伴。AI 首次发送状态后会自动出现在这里。")
                .setPositiveButton("接入 AI", (d, w) -> showConnection()).setNegativeButton("关闭", null).show();
            return;
        }
        String[] labels = new String[agents.size()];
        for (int i = 0; i < agents.size(); i++) {
            AgentStore.Agent a = agents.get(i);
            labels[i] = app.environmentName(a) + " · " + a.name + " · "
                + stateLabel(a.effectiveState(System.currentTimeMillis())) + "\n" + a.id;
        }
        new AlertDialog.Builder(this).setTitle("伙伴管理 · 选择聊天").setItems(labels, (d, index) -> {
            AgentStore.Agent a = agents.get(index);
            new AlertDialog.Builder(this).setTitle(a.name).setMessage("运行环境：" + app.environmentName(a)
                + "\n环境 ID：" + a.environmentId + "\n聊天 ID：" + a.id
                + "\n当前任务：" + (a.task.isEmpty() ? "无" : a.task)
                + "\n\n重命名环境会同步更新这个环境下的所有聊天。移除只删除本机记录；要撤销访问，请更换配对密钥。")
                .setPositiveButton("查看伙伴", (x, y) -> { pinned = a.id; render(); })
                .setNeutralButton("重命名环境", (x, y) -> renameEnvironment(a))
                .setNegativeButton("移除聊天", (x, y) -> new AlertDialog.Builder(this).setTitle("移除 " + a.name + "？")
                    .setMessage("只删除手机上的这条聊天记录。")
                    .setNegativeButton("取消", null).setPositiveButton("移除", (z, w) -> { app.remove(a.id); render(); }).show()).show();
        }).setNegativeButton("关闭", null).show();
    }

    private void showSessions() {
        final List<AgentStore.Agent> agents = new ArrayList<>();
        for (AgentStore.Agent a : app.store.snapshot()) {
            String state = a.effectiveState(System.currentTimeMillis());
            if (state.equals("working") || state.equals("waiting") || state.equals("error")) agents.add(a);
        }
        if (agents.isEmpty()) return;
        String[] labels = new String[agents.size()];
        for (int i = 0; i < agents.size(); i++) {
            AgentStore.Agent a = agents.get(i);
            labels[i] = app.environmentName(a) + "\n" + a.name + " · "
                + stateLabel(a.effectiveState(System.currentTimeMillis()));
        }
        new AlertDialog.Builder(this).setTitle("活跃聊天 · " + agents.size())
            .setItems(labels, (dialog, index) -> { pinned = agents.get(index).id; render(); })
            .setNegativeButton("关闭", null).show();
    }

    private void renameEnvironment(AgentStore.Agent agent) {
        EditText input = new EditText(this);
        input.setSingleLine(true); input.setText(app.environmentName(agent));
        input.setSelection(input.length()); input.setTextSize(16);
        input.setPadding(dp(16), dp(10), dp(16), dp(10));
        new AlertDialog.Builder(this).setTitle("设置运行环境名称")
            .setMessage("同一环境下的所有聊天都会使用这个名称。")
            .setView(input)
            .setNegativeButton("取消", null)
            .setPositiveButton("保存", (dialog, which) -> {
                String value = input.getText().toString().trim();
                if (app.renameEnvironment(agent.environmentId, value)) {
                    rosterSignature = ""; render();
                } else Toast.makeText(this, "名称不能为空，最多 48 个字符", Toast.LENGTH_SHORT).show();
            }).show();
    }

    private void showConnection() {
        String ip = AppState.address(); String base = "http://" + (ip == null ? "手机IP" : ip) + ":" + AppState.PORT;
        LinearLayout layout = new LinearLayout(this); layout.setOrientation(LinearLayout.VERTICAL); layout.setPadding(dp(24), dp(8), dp(24), dp(8));
        TextView explanation = text((ip == null ? "手机尚未连接 Wi-Fi。先让手机与 AI 所在设备连接同一局域网。\n\n" : "让 AI 所在设备与手机处于同一可信局域网。\n\n")
            + "手机根地址（钩子接入）：\n" + base + "\n\nMCP 地址（可选）：\n" + base + "/mcp\n\n配对密钥（仅分享给要接入的 AI）：\n" + app.token
            + "\n\n认证：Authorization: Bearer <配对密钥>\n\n每条聊天使用独立 agent_id；同一台电脑或运行环境的聊天共用 environment_id。环境名称首次上报后可在手机管理界面修改。"
            + "\n\n连接使用明文 HTTP，仅适合可信局域网，请勿暴露到公网。"
            + "\n\n常亮只在本应用可见时生效；电源键仍可手动熄屏。", 14, FG);
        explanation.setTextIsSelectable(true); layout.addView(explanation);
        Button rotate = button("更换配对密钥", v -> new AlertDialog.Builder(this)
            .setTitle("更换配对密钥？")
            .setMessage("已连接的 AI 将无法继续访问，直到更新它们的密钥。")
            .setNegativeButton("取消", null)
            .setPositiveButton("更换", (dialog, which) -> {
                String oldToken = app.token;
                if (app.rotateToken()) {
                    explanation.setText(explanation.getText().toString().replace(oldToken, app.token));
                    Toast.makeText(this, "密钥已更换，请更新 AI 的连接配置", Toast.LENGTH_LONG).show();
                } else Toast.makeText(this, "无法保存密钥，请重试", Toast.LENGTH_LONG).show();
            }).show());
        LinearLayout.LayoutParams rotateParams = new LinearLayout.LayoutParams(-2, dp(44));
        rotateParams.topMargin = dp(16); layout.addView(rotate, rotateParams);
        ScrollView scroll = new ScrollView(this); scroll.addView(layout);
        new AlertDialog.Builder(this).setTitle("连接桌面伙伴").setView(scroll)
            .setPositiveButton("复制接入配置", (d, w) -> {
                try {
                    JSONObject config = new JSONObject().put("phone_url", base).put("pairing_token", app.token)
                        .put("mcp_url", base + "/mcp");
                    ClipboardManager clipboard = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                    clipboard.setPrimaryClip(ClipData.newPlainText("桌面伙伴接入配置", config.toString(2)));
                    Toast.makeText(this, "已复制地址和配对密钥", Toast.LENGTH_SHORT).show();
                } catch (Exception ignored) { }
            }).setNeutralButton("Wi-Fi 设置", (d, w) -> startActivity(new Intent(Settings.ACTION_WIFI_SETTINGS)))
            .setNegativeButton("关闭", null).show();
    }
}
