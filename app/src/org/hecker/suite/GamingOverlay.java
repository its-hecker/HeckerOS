// SPDX-License-Identifier: Apache-2.0
package org.hecker.suite;

import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.hardware.display.DisplayManager;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.WindowMetrics;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import java.util.List;

/** Compact native game tools. Only this panel's bounds intercept touches; the game stays visible. */
final class GamingOverlay {
    interface Actions {
        void panelChanged(boolean open);
        void clean(); void screenshot(); void record(); void focus(); void internet();
        void shortcut(String pkg); void chooseShortcuts(); void toggleShortcut(String pkg);
        void brightness(float brightness); int brightnessLevel();
        boolean performanceSupported(); boolean modeSupported(int mode); int gameMode(); void gameMode(int mode);
        String gameLabel(); android.graphics.drawable.Drawable gameIcon(); void gameSpace();
        int bypassState(); void toggle(String key);
    }
    private final Context c;
    private final WindowManager wm;
    private final Actions actions;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private View handle, panel, touchLock;
    private ScrollView content;
    private GamingBoosterUi.MetricPill hud;
    private TextView fpsText, ramText, recordText, systemText, bypassText;
    private GamingBoosterUi.LoadBar cpuBar, gpuBar;
    private GamingUi.Chart chart;
    private GamingBoosterUi.GlassSlider volumeSlider,brightnessSlider;
    private int cpu=-1, gpu=-1, ram=-1, page;
    private WindowManager.LayoutParams hudParams;
    private WindowManager.LayoutParams panelParams;
    private String fps = "—", temperature = "—", battery = "—", wifi = "—";
    private boolean visible, open, captureHidden;
    private List<GamingCatalog.App> picker;
    private final Runnable unlock = this::unlock;
    // Auto-hide: the floating shortcut rests as a small edge arrow and expands when tapped.
    private View handleIcon, handleArrow;
    private WindowManager.LayoutParams handleParams;
    private boolean handleCollapsed;
    private final Runnable collapseHandle = () -> setHandleCollapsed(true);
    // Danmaku: a non-touchable, non-focusable layer that scrolls notification lines across the game.
    private FrameLayout danmakuLayer;
    private final long[] danmakuFree = new long[3];
    private int danmakuActive;
    private final Runnable removeDanmaku = this::removeDanmakuLayer;

    GamingOverlay(Context context, Actions actions) {
        Context display = context.createDisplayContext(context.getSystemService(DisplayManager.class).getDisplay(0));
        c = display.createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null);
        wm = c.getSystemService(WindowManager.class);
        this.actions = actions;
    }
    boolean isOpen() { return open; }
    private int dp(float value) { return GamingUi.dp(c, value); }
    private boolean left() { return GamingPrefs.get(c).getBoolean("left", false); }
    private WindowManager.LayoutParams params(int width, int height, boolean focusable) {
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(width, height,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                | (focusable ? 0 : WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE), PixelFormat.TRANSLUCENT);
        p.setTitle("Hecker Game Space");
        p.gravity = Gravity.LEFT | Gravity.TOP;
        p.setFitInsetsTypes(0);
        p.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        return p;
    }
    void show() { show(true); }
    private void show(boolean expanded) {
        if (visible) return;
        visible = true;
        try {
            buildHandle();
            if (GamingPrefs.get(c).getBoolean("fps", true)) buildHud();
            if (expanded) openPanel();
        } catch (RuntimeException e) { hide(); throw e; }
    }
    void hide() {
        visible = false; captureHidden = false;
        handler.removeCallbacks(collapseHandle);
        closePanel(); unlock(); remove(handle); remove(hud); removeDanmakuLayer();
        handle = null; hud = null; handleIcon = null; handleArrow = null; handleParams = null;
    }
    void restyle() {
        boolean wasVisible = visible, wasOpen = open;
        List<GamingCatalog.App> oldPicker = picker;
        int oldPage=page, oldScroll=content==null?0:content.getScrollY();
        hide(); page=oldPage;
        if (wasVisible) {
            show(wasOpen);
            if (wasOpen && oldPicker != null) showShortcutPicker(oldPicker);
            else if (content!=null) content.post(()->{if(content!=null)content.scrollTo(0,oldScroll);});
        }
    }
    /** Ordinary state changes must not remove the focused overlay window. */
    void refresh() {
        if (!open || content == null) return;
        if (picker != null) { showShortcutPicker(picker); return; }
        ScrollView target = content;
        int scroll = target.getScrollY();
        showPage();
        target.post(() -> { if (open && content == target) target.scrollTo(0, scroll); });
    }
    private String sizeKey(String dimension) {
        return positionKey("panel", dimension);
    }
    private String positionKey(String surface, String dimension) {
        Rect screen=wm.getCurrentWindowMetrics().getBounds();
        return surface+"_"+dimension+(screen.width()>screen.height()?"_landscape":"_portrait");
    }
    private GamingWindowBounds placement(String surface, WindowManager.LayoutParams p) {
        WindowMetrics metrics=wm.getCurrentWindowMetrics();
        Rect screen=metrics.getBounds();
        Insets bars=metrics.getWindowInsets().getInsetsIgnoringVisibility(
                WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
        int margin=dp("handle".equals(surface)?2:"panel".equals(surface)?8:6);
        int verticalMargin="panel".equals(surface)?dp(4):margin;
        return new GamingWindowBounds(bars.left+margin,bars.top+verticalMargin,
                screen.width()-bars.right-margin,screen.height()-bars.bottom-verticalMargin,p.width,p.height);
    }
    private void restorePosition(String surface, WindowManager.LayoutParams p, float x, float y) {
        GamingWindowBounds bounds=placement(surface,p);
        // Migrate the old HUD position only; other surfaces have independent orientation defaults.
        float legacyX="hud".equals(surface)?GamingPrefs.get(c).getFloat("hud_x",x):x;
        float legacyY="hud".equals(surface)?GamingPrefs.get(c).getFloat("hud_y",y):y;
        p.x=bounds.fromX(GamingPrefs.get(c).getFloat(positionKey(surface,"x"),legacyX));
        p.y=bounds.fromY(GamingPrefs.get(c).getFloat(positionKey(surface,"y"),legacyY));
    }
    private void savePosition(String surface, WindowManager.LayoutParams p) {
        GamingWindowBounds bounds=placement(surface,p);
        GamingPrefs.get(c).edit().putFloat(positionKey(surface,"x"),bounds.fractionX(p.x))
                .putFloat(positionKey(surface,"y"),bounds.fractionY(p.y)).apply();
        if ("handle".equals(surface) && autohide() && handle != null && p == handleParams) dockHandle(p);
    }
    private void move(String surface, View window, WindowManager.LayoutParams p, int x, int y) {
        if(!window.isAttachedToWindow())return;
        GamingWindowBounds bounds=placement(surface,p);
        p.x=bounds.x(x);p.y=bounds.y(y);wm.updateViewLayout(window,p);
    }
    /** Only a dedicated grip consumes drag gestures; panel controls keep their own touch streams. */
    private void draggable(View grip, View window, WindowManager.LayoutParams p, String surface, boolean edge) {
        final int slop=ViewConfiguration.get(c).getScaledTouchSlop();
        grip.setOnTouchListener(new View.OnTouchListener(){
            float x,y;int px,py;boolean moved,active;
            public boolean onTouch(View view,MotionEvent event){
                if(!window.isAttachedToWindow()){active=false;return true;}
                switch(event.getActionMasked()){
                    case MotionEvent.ACTION_DOWN:
                        x=event.getRawX();y=event.getRawY();px=p.x;py=p.y;moved=false;active=true;return true;
                    case MotionEvent.ACTION_POINTER_DOWN:
                    case MotionEvent.ACTION_CANCEL:
                        if(active)move(surface,window,p,px,py);
                        active=false;return true;
                    case MotionEvent.ACTION_MOVE:
                        if(!active)return true;
                        float dx=event.getRawX()-x,dy=event.getRawY()-y;
                        if(edge&&!moved&&(left()?dx:-dx)>dp(12)&&Math.abs(dx)>Math.abs(dy)){
                            active=false;openPanel();return true;
                        }
                        moved|=edge?(Math.abs(dy)>slop&&Math.abs(dy)>=Math.abs(dx)):Math.hypot(dx,dy)>slop;
                        if(moved)move(surface,window,p,px+(edge?0:Math.round(dx)),py+Math.round(dy));
                        return true;
                    case MotionEvent.ACTION_UP:
                        if(active){if(moved)savePosition(surface,p);
                            else if(Math.hypot(event.getRawX()-x,event.getRawY()-y)<=slop)view.performClick();}
                        active=false;return true;
                    default:return true;
                }
            }
        });
        grip.setAccessibilityDelegate(new View.AccessibilityDelegate(){
            @Override public void onInitializeAccessibilityNodeInfo(View host,AccessibilityNodeInfo info){
                super.onInitializeAccessibilityNodeInfo(host,info);
                info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_UP);
                info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_DOWN);
                if(!edge){info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_LEFT);
                    info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_RIGHT);}
            }
            @Override public boolean performAccessibilityAction(View host,int action,android.os.Bundle arguments){
                if(!window.isAttachedToWindow())return false;
                int dx=0,dy=0,step=dp(24);
                if(action==AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_UP.getId())dy=-step;
                else if(action==AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_DOWN.getId())dy=step;
                else if(!edge&&action==AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_LEFT.getId())dx=-step;
                else if(!edge&&action==AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_RIGHT.getId())dx=step;
                else return super.performAccessibilityAction(host,action,arguments);
                move(surface,window,p,p.x+dx,p.y+dy);savePosition(surface,p);return true;
            }
        });
    }
    private GamingPanelLayout panelSize(int width, int height) {
        WindowMetrics metrics=wm.getCurrentWindowMetrics(); Rect screen=metrics.getBounds();
        Insets bars=metrics.getWindowInsets().getInsetsIgnoringVisibility(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
        float density=c.getResources().getDisplayMetrics().density;
        return GamingPanelLayout.resize((int)((screen.width()-bars.left-bars.right)/density),
                (int)((screen.height()-bars.top-bars.bottom)/density),width,height);
    }
    private void resize(int width, int height, boolean save) {
        if (!open || panel == null || panelParams == null) return;
        GamingPanelLayout bounds=panelSize(width,height);
        panelParams.width=dp(bounds.width);panelParams.height=dp(bounds.height);
        move("panel",panel,panelParams,panelParams.x,panelParams.y);
        if(save){GamingPrefs.get(c).edit().putInt(sizeKey("width"),bounds.width).putInt(sizeKey("height"),bounds.height).apply();
            savePosition("panel",panelParams);}
    }
    private void buildHandle() {
        FrameLayout v = new FrameLayout(c);
        v.setBackground(GamingBoosterUi.glass(c, 0xd90b101b, 16));
        GamingUi.Icon icon = new GamingUi.Icon(c, "gamepad", Color.WHITE);
        v.addView(icon, new FrameLayout.LayoutParams(dp(18), dp(18), Gravity.CENTER));
        GamingUi.Icon arrow = new GamingUi.Icon(c, "back", Color.WHITE);
        v.addView(arrow, new FrameLayout.LayoutParams(dp(14), dp(14), Gravity.CENTER));
        v.setFocusable(true);
        v.setOnClickListener(w -> { if (handleCollapsed) setHandleCollapsed(false); else openPanel(); });
        WindowManager.LayoutParams p = params(dp(48), dp(48), false);
        restorePosition("handle",p,left()?0f:1f,.5f);
        draggable(v,v,p,"handle",false);
        handleIcon = icon; handleArrow = arrow; handleParams = p;
        handleCollapsed = autohide();
        applyHandleState(v, p);
        wm.addView(v, p); handle = v;
    }
    private boolean autohide() { return GamingPrefs.get(c).getBoolean("autohide_handle", true); }
    /** Sizes the shortcut as an edge arrow or the full button and keeps it docked to its screen edge. */
    private void applyHandleState(View v, WindowManager.LayoutParams p) {
        boolean tab = handleCollapsed;
        boolean onLeft = GamingPrefs.get(c).getFloat(positionKey("handle","x"), left()?0f:1f) < .5f;
        handleIcon.setVisibility(tab ? View.GONE : View.VISIBLE);
        handleArrow.setVisibility(tab ? View.VISIBLE : View.GONE);
        handleArrow.setRotation(onLeft ? 180f : 0f);
        v.setAlpha(tab ? .75f : 1f);
        v.setContentDescription(c.getString(tab ? R.string.gaming_handle_show : R.string.gaming_handle_move));
        p.width = tab ? dp(22) : dp(48);
        p.height = tab ? dp(44) : dp(48);
        if (autohide()) {
            GamingWindowBounds bounds = placement("handle", p);
            p.x = bounds.fromX(onLeft ? 0f : 1f);
            p.y = bounds.fromY(GamingPrefs.get(c).getFloat(positionKey("handle","y"), .5f));
        } else restorePosition("handle",p,left()?0f:1f,.5f);
        if (v.isAttachedToWindow()) wm.updateViewLayout(v, p);
    }
    private void setHandleCollapsed(boolean collapsed) {
        handler.removeCallbacks(collapseHandle);
        if (handle == null || handleParams == null) return;
        handleCollapsed = collapsed && autohide();
        applyHandleState(handle, handleParams);
        if (!handleCollapsed && autohide() && !open) handler.postDelayed(collapseHandle, 4000);
    }
    /** After a drag, snap the shortcut to the nearest screen edge so the arrow never floats mid-screen. */
    private void dockHandle(WindowManager.LayoutParams p) {
        boolean onLeft = GamingPrefs.get(c).getFloat(positionKey("handle","x"), 1f) < .5f;
        GamingPrefs.get(c).edit().putFloat(positionKey("handle","x"), onLeft ? 0f : 1f).apply();
        applyHandleState(handle, p);
        handler.removeCallbacks(collapseHandle);
        if (!handleCollapsed && !open) handler.postDelayed(collapseHandle, 4000);
    }
    private void buildHud() {
        hud = new GamingBoosterUi.MetricPill(c); hud.setFocusable(true);
        hud.setContentDescription(c.getString(R.string.gaming_open_dashboard));
        WindowMetrics metrics=wm.getCurrentWindowMetrics();
        Rect screen=metrics.getBounds();
        Insets insets=metrics.getWindowInsets().getInsetsIgnoringVisibility(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
        final int width=Math.min(dp(246),Math.max(1,screen.width()-insets.left-insets.right-dp(12)));
        hudParams = params(width, Math.min(GamingBoosterUi.MetricPill.height(c),Math.max(1,screen.height()-insets.top-insets.bottom-dp(12))), false);
        restorePosition("hud",hudParams,1f,0f);
        hud.setOnClickListener(v -> openPanel());
        draggable(hud,hud,hudParams,"hud",false);
        wm.addView(hud, hudParams); update(fps, temperature, battery, wifi);
    }
    void openPanel() {
        if (!visible || open || captureHidden) return;
        handler.removeCallbacks(collapseHandle);
        open=true; picker=null;
        GamingPanelLayout bounds = panelSize(GamingPrefs.get(c).getInt(sizeKey("width"),0),
                GamingPrefs.get(c).getInt(sizeKey("height"),0));
        LinearLayout shell = new LinearLayout(c) {
            @Override public boolean dispatchTouchEvent(MotionEvent event) {
                if (event.getActionMasked() == MotionEvent.ACTION_OUTSIDE) { closePanel(); return true; }
                return super.dispatchTouchEvent(event);
            }
            @Override public boolean dispatchKeyEvent(KeyEvent event) {
                if (event.getKeyCode() == KeyEvent.KEYCODE_BACK) {
                    if (event.getAction() == KeyEvent.ACTION_UP) { if(page!=0||picker!=null){page=0;picker=null;showPage();}else closePanel(); }
                    return true;
                }
                return super.dispatchKeyEvent(event);
            }
        };
        shell.setOrientation(LinearLayout.VERTICAL);
        shell.setBackground(GamingBoosterUi.glass(c,0xc90b101b,20));
        shell.setPadding(dp(10),dp(10),dp(10),dp(8));
        shell.setElevation(dp(10)); shell.setFocusableInTouchMode(true);
        WindowManager.LayoutParams p=params(dp(bounds.width),dp(bounds.height),true);
        restorePosition("panel",p,left()?0f:1f,.5f);
        TextView drag=GamingUi.text(c,"•••",16,GamingBoosterUi.MUTED,false);
        drag.setGravity(Gravity.CENTER);drag.setFocusable(true);
        drag.setContentDescription(c.getString(R.string.gaming_dashboard_move));
        drag.setOnClickListener(v->drag.announceForAccessibility(c.getString(R.string.gaming_dashboard_move)));
        draggable(drag,shell,p,"panel",false);
        shell.addView(drag,new LinearLayout.LayoutParams(-1,dp(28)));
        content=new ScrollView(c); content.setFillViewport(false); content.setVerticalScrollBarEnabled(false); content.setHorizontalScrollBarEnabled(false);
        // A slim draggable bar beside the tiles lets the page be scrolled without swiping over the buttons.
        LinearLayout body=new LinearLayout(c); body.setOrientation(LinearLayout.HORIZONTAL);
        body.addView(content,new LinearLayout.LayoutParams(0,-1,1));
        body.addView(new GamingScrollBar(c,content),new LinearLayout.LayoutParams(dp(16),-1));
        shell.addView(body,new LinearLayout.LayoutParams(-1,0,1));
        showPage(); buildDock(shell); buildResizeGrip(shell);
        try {
            wm.addView(shell, p); panel=shell; panelParams=p; shell.requestFocus();
            if (handle != null) handle.setVisibility(View.GONE);
            if (hud != null) hud.setVisibility(View.GONE);
            actions.panelChanged(true);
        } catch (RuntimeException e) { open=false; throw e; }
    }
    private void showPage() {
        ScrollView target=content;
        if (!open || target == null) return;
        clearTelemetry();
        LinearLayout main=GamingUi.column(c);
        if(page==1)buildSettings(main);else if(page==2)buildMonitor(main);else buildTools(main);
        // A delayed click may refer to a page from the previous game/window.
        if (!open || content != target) return;
        target.removeAllViews();target.addView(main);target.scrollTo(0,0);
        update(fps,temperature,battery,wifi);
    }
    private View iconButton(String icon, int title, Runnable action) {
        FrameLayout v=new FrameLayout(c);
        v.addView(new GamingUi.Icon(c, icon, GamingUi.MUTED),
                new FrameLayout.LayoutParams(dp(18), dp(18), Gravity.CENTER));
        v.setContentDescription(c.getString(title)); v.setFocusable(true);
        v.setOnClickListener(w -> { if (open && w.isAttachedToWindow()) action.run(); }); return v;
    }
    private void buildTools(LinearLayout main) {
        Rect bounds = wm.getCurrentWindowMetrics().getBounds();
        if (bounds.width() > bounds.height()) { buildCompactTools(main); return; }
        FrameLayout header=new FrameLayout(c);
        header.addView(new GamingBoosterUi.Rings(c,actions.gameMode()),new FrameLayout.LayoutParams(-1,-1));
        LinearLayout top=GamingUi.row(c);top.setPadding(dp(10),dp(8),dp(10),0);
        cpuBar=new GamingBoosterUi.LoadBar(c,"CPU",actions.gameMode());
        top.addView(cpuBar,new LinearLayout.LayoutParams(dp(24),dp(55)));
        LinearLayout frames=metric("FPS",fps,22);fpsText=(TextView)frames.getChildAt(1);
        top.addView(frames,new LinearLayout.LayoutParams(0,dp(58),1));
        ImageView game=new ImageView(c);game.setImageDrawable(actions.gameIcon());game.setContentDescription(actions.gameLabel());
        top.addView(game,new LinearLayout.LayoutParams(dp(48),dp(48)));
        LinearLayout memory=metric("RAM",number(ram),22);ramText=(TextView)memory.getChildAt(1);
        top.addView(memory,new LinearLayout.LayoutParams(0,dp(58),1));
        gpuBar=new GamingBoosterUi.LoadBar(c,"GPU",actions.gameMode());top.addView(gpuBar,new LinearLayout.LayoutParams(dp(24),dp(55)));
        header.addView(top,new FrameLayout.LayoutParams(-1,dp(60),Gravity.TOP));
        LinearLayout modes=GamingUi.row(c);modes.setPadding(dp(6),0,dp(6),dp(8));
        mode(modes,R.string.gaming_performance,2);mode(modes,R.string.gaming_balanced,1);mode(modes,R.string.gaming_battery_saver,3);
        header.addView(modes,new FrameLayout.LayoutParams(-1,dp(45),Gravity.BOTTOM));
        main.addView(header,new LinearLayout.LayoutParams(-1,dp(102)));GamingUi.gap(main,12);
        buildActionTiles(main);
    }
    private void buildCompactTools(LinearLayout main) {
        LinearLayout metrics = GamingUi.row(c);
        cpuBar = new GamingBoosterUi.LoadBar(c, "CPU", actions.gameMode());
        metrics.addView(cpuBar, new LinearLayout.LayoutParams(dp(24), dp(55)));
        LinearLayout frames = metric("FPS", fps, 20); fpsText = (TextView) frames.getChildAt(1);
        metrics.addView(frames, new LinearLayout.LayoutParams(0, dp(44), 1));
        ImageView game = new ImageView(c); game.setImageDrawable(actions.gameIcon()); game.setContentDescription(actions.gameLabel());
        metrics.addView(game, new LinearLayout.LayoutParams(dp(32), dp(32)));
        LinearLayout memory = metric("RAM", number(ram), 20); ramText = (TextView) memory.getChildAt(1);
        metrics.addView(memory, new LinearLayout.LayoutParams(0, dp(44), 1));
        gpuBar = new GamingBoosterUi.LoadBar(c, "GPU", actions.gameMode());
        metrics.addView(gpuBar, new LinearLayout.LayoutParams(dp(24), dp(55))); main.addView(metrics);
        LinearLayout modes = GamingUi.row(c);
        mode(modes, R.string.gaming_performance, 2); mode(modes, R.string.gaming_balanced, 1); mode(modes, R.string.gaming_battery_saver, 3);
        main.addView(modes, new LinearLayout.LayoutParams(-1, dp(44)));
        buildActionTiles(main);
    }
    /** Keep the same three-column order in both orientations. Controls scroll above the dock. */
    private void buildActionTiles(LinearLayout main) {
        LinearLayout first = GamingUi.row(c);
        tile(first, R.string.gaming_game_mode, pref("focus"), actions::focus);
        tile(first, R.string.gaming_screenshot, false, actions::screenshot);
        recordText = tile(first, GamingRecordingService.recording ? R.string.gaming_stop_record : R.string.gaming_record,
                GamingRecordingService.recording, actions::record);
        toolRow(main, first);

        AudioManager audio = c.getSystemService(AudioManager.class);
        LinearLayout sliders = GamingUi.row(c);
        brightnessSlider = new GamingBoosterUi.GlassSlider(c, "sun", c.getString(R.string.gaming_brightness),
                0, 255, actions.brightnessLevel(), value -> actions.brightness(Math.max(.01f, value / 255f)));
        volumeSlider = new GamingBoosterUi.GlassSlider(c, "volume", c.getString(R.string.gaming_volume),
                audio.getStreamMinVolume(AudioManager.STREAM_MUSIC), audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC),
                audio.getStreamVolume(AudioManager.STREAM_MUSIC), value -> audio.setStreamVolume(AudioManager.STREAM_MUSIC, value, 0));
        for (View slider : new View[] { brightnessSlider, volumeSlider }) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(44), 1);
            p.setMargins(dp(3), dp(3), dp(3), dp(3)); sliders.addView(slider, p);
        }
        main.addView(sliders); GamingUi.gap(main, 5);

        LinearLayout second = GamingUi.row(c);
        tile(second, R.string.gaming_block_navigation, pref("block_navigation"), () -> actions.toggle("block_navigation"));
        tile(second, R.string.gaming_block_edge, pref("block_edge"), () -> actions.toggle("block_edge"));
        tile(second, R.string.gaming_block_brightness, pref("block_brightness"), () -> actions.toggle("block_brightness"));
        toolRow(main, second);
        LinearLayout third = GamingUi.row(c);
        tile(third, R.string.gaming_block_assistant, pref("block_assistant"), () -> actions.toggle("block_assistant"));
        tile(third, R.string.gaming_floating_menu, GamingPrefs.get(c).getBoolean("fps", true), () -> actions.toggle("fps"));
        tile(third, R.string.gaming_system_monitor, false, () -> { page = 2; showPage(); });
        toolRow(main, third);
        LinearLayout last = GamingUi.row(c);
        tile(last, R.string.gaming_booster_settings, false, () -> { page = 1; showPage(); });
        tile(last, R.string.gaming_danmaku, pref("danmaku"), () -> actions.toggle("danmaku"));
        tile(last, R.string.gaming_autohide_icon, GamingPrefs.get(c).getBoolean("autohide_handle", true), () -> actions.toggle("autohide_handle"));
        toolRow(main, last);
    }
    private void toolRow(LinearLayout main, LinearLayout row) {
        for (int i = 0; i < row.getChildCount(); i++) {
            if (row.getChildAt(i) instanceof TextView) {
                TextView tile = (TextView) row.getChildAt(i);
                tile.setTextSize(11); tile.setMinHeight(dp(48));
            }
        }
        main.addView(row); GamingUi.gap(main, 5);
    }
    private boolean pref(String key){return GamingPrefs.get(c).getBoolean(key,false);}
    private String number(int value){return value<0?"—":Integer.toString(value);}
    private LinearLayout metric(String label,String value,int size){
        LinearLayout v=GamingUi.column(c);v.setGravity(Gravity.CENTER);
        TextView name=GamingUi.text(c,label,9,GamingBoosterUi.MUTED,false);name.setGravity(Gravity.CENTER);v.addView(name);
        TextView n=GamingUi.text(c,value,size,Color.WHITE,false);n.setGravity(Gravity.CENTER);n.setSingleLine();v.addView(n);return v;
    }
    private void mode(LinearLayout row,int label,int mode){
        boolean selected=actions.gameMode()==mode,supported=actions.modeSupported(mode);
        TextView v=GamingUi.text(c,c.getString(label),12,selected?Color.WHITE:GamingBoosterUi.MUTED,false);
        v.setGravity(Gravity.CENTER);v.setSingleLine();v.setTextScaleX(.92f);v.setFocusable(true);v.setSelected(selected);
        v.setBackground(GamingBoosterUi.mode(c,mode,selected));v.setEnabled(supported);v.setAlpha(supported?1f:.46f);v.setOnClickListener(w->{if(open&&w.isAttachedToWindow())actions.gameMode(mode);});
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(selected?34:27),selected?1.2f:1f);p.setMargins(dp(3),0,dp(3),0);row.addView(v,p);
    }
    private TextView tile(LinearLayout row,int label,boolean selected,Runnable action){
        TextView v=GamingUi.text(c,c.getString(label),12,Color.WHITE,false);v.setGravity(Gravity.CENTER);
        v.setPadding(dp(6),dp(4),dp(6),dp(4));v.setMaxLines(2);v.setMinHeight(dp(44));
        v.setBackground(GamingBoosterUi.glass(c,selected?0xc546527c:0xef272e3d,28));
        v.setFocusable(true);v.setSelected(selected);v.setOnClickListener(w->action.run());
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-2,1);p.setMargins(dp(3),0,dp(3),0);row.addView(v,p);return v;
    }
    private void actionRow(LinearLayout main,int a,boolean selectedA,Runnable runA,int b,boolean selectedB,Runnable runB){
        LinearLayout row=GamingUi.row(c);tile(row,a,selectedA,runA);tile(row,b,selectedB,runB);main.addView(row);GamingUi.gap(main,8);
    }
    private interface Progress{void change(int value);}
    private void slider(LinearLayout main,String icon,int label,int min,int max,int value,Progress action){
        GamingBoosterUi.GlassSlider slider=new GamingBoosterUi.GlassSlider(c,icon,c.getString(label),min,max,value,action::change);
        if(icon.equals("sun"))brightnessSlider=slider;else volumeSlider=slider;
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,dp(44));p.setMargins(dp(3),dp(4),dp(3),dp(4));main.addView(slider,p);
    }
    private void title(LinearLayout main,int label){
        LinearLayout row=GamingUi.row(c);row.addView(iconButton("back",R.string.back,()->{page=0;showPage();}),new LinearLayout.LayoutParams(dp(32),dp(44)));
        GamingUi.weighted(row,GamingUi.text(c,c.getString(label),18,Color.WHITE,false));
        row.addView(iconButton("close",R.string.gaming_close_dashboard,this::closePanel),new LinearLayout.LayoutParams(dp(36),dp(44)));main.addView(row);GamingUi.gap(main,10);
    }
    private int bypassMessage(int state){
        return state<0?R.string.gaming_bypass_missing:state==5?R.string.gaming_bypass_permission:state==1?R.string.gaming_bypass_active:state==2?R.string.gaming_bypass_connect:
                state==3?R.string.gaming_bypass_battery:state==4?R.string.gaming_bypass_error:R.string.gaming_bypass_ready;
    }
    private void buildSettings(LinearLayout main){
        title(main,R.string.gaming_booster_settings);
        sizeControl(main,R.string.gaming_dashboard_width,true);
        sizeControl(main,R.string.gaming_dashboard_height,false);
        LinearLayout charging=GamingUi.column(c);charging.setPadding(dp(16),dp(16),dp(16),dp(16));charging.setBackground(GamingBoosterUi.glass(c,0xa6000000,20));
        charging.addView(GamingUi.text(c,c.getString(R.string.gaming_bypass),14,Color.WHITE,false));GamingUi.gap(charging,10);
        int state=actions.bypassState();bypassText=GamingUi.text(c,c.getString(bypassMessage(state)),12,GamingBoosterUi.MUTED,false);charging.addView(bypassText);GamingUi.gap(charging,12);
        LinearLayout options=GamingUi.row(c);
        tile(options,R.string.gaming_bypass_off,!pref("bypass"),()->{if(pref("bypass"))actions.toggle("bypass");});
        TextView on=tile(options,R.string.gaming_bypass_on,pref("bypass"),()->{if(!pref("bypass"))actions.toggle("bypass");});on.setEnabled(state>=0&&state!=5);on.setAlpha(state<0||state==5?.4f:1f);charging.addView(options);main.addView(charging);
        GamingUi.gap(main,12);main.addView(GamingUi.button(c,c.getString(R.string.gaming_open_library),false,()->{closePanel();actions.gameSpace();}));
    }
    private void sizeControl(LinearLayout main,int label,boolean width){
        main.addView(GamingUi.text(c,c.getString(label),12,GamingBoosterUi.MUTED,false));
        GamingPanelLayout max=panelSize(Integer.MAX_VALUE,Integer.MAX_VALUE);
        GamingPanelLayout saved=panelSize(GamingPrefs.get(c).getInt(sizeKey("width"),0),GamingPrefs.get(c).getInt(sizeKey("height"),0));
        int limit=width?max.width:max.height,minimum=Math.min(width?220:240,limit);
        SeekBar bar=new SeekBar(c);bar.setContentDescription(c.getString(label));bar.setMin(minimum);bar.setMax(limit);
        bar.setProgress(width?saved.width:saved.height);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            boolean tracking;
            public void onStartTrackingTouch(SeekBar b){tracking=true;}
            public void onProgressChanged(SeekBar b,int value,boolean user){
                if(user&&panelParams!=null)resize(width?value:Math.round(panelParams.width/c.getResources().getDisplayMetrics().density),
                        width?Math.round(panelParams.height/c.getResources().getDisplayMetrics().density):value,!tracking);
            }
            public void onStopTrackingTouch(SeekBar b){tracking=false;if(panelParams!=null)resize(Math.round(panelParams.width/c.getResources().getDisplayMetrics().density),Math.round(panelParams.height/c.getResources().getDisplayMetrics().density),true);}
        });
        main.addView(bar,new LinearLayout.LayoutParams(-1,dp(48)));
    }
    private void buildResizeGrip(LinearLayout shell){
        TextView grip=GamingUi.text(c,"↔  ↕",16,GamingBoosterUi.MUTED,false);
        grip.setGravity(Gravity.CENTER);grip.setFocusable(true);grip.setContentDescription(c.getString(R.string.gaming_dashboard_resize));
        grip.setOnClickListener(v->{if(open){page=1;showPage();}});
        grip.setOnTouchListener(new View.OnTouchListener(){
            float x,y;int width,height;boolean moved;
            public boolean onTouch(View view,MotionEvent e){
                if(!open||panelParams==null)return false;
                float density=c.getResources().getDisplayMetrics().density;
                if(e.getActionMasked()==MotionEvent.ACTION_DOWN){x=e.getRawX();y=e.getRawY();width=panelParams.width;height=panelParams.height;moved=false;return true;}
                if(e.getActionMasked()==MotionEvent.ACTION_MOVE){
                    moved|=Math.hypot(e.getRawX()-x,e.getRawY()-y)>dp(8);
                    if(moved)resize(Math.round((width+(left()?1:-1)*(e.getRawX()-x))/density),Math.round((height+2*(e.getRawY()-y))/density),false);
                    return true;
                }
                if(e.getActionMasked()==MotionEvent.ACTION_UP){
                    if(moved)resize(Math.round(panelParams.width/density),Math.round(panelParams.height/density),true);else view.performClick();
                    return true;
                }
                if(e.getActionMasked()==MotionEvent.ACTION_CANCEL){resize(Math.round(width/density),Math.round(height/density),false);return true;}
                return true;
            }
        });
        shell.addView(grip,new LinearLayout.LayoutParams(-1,dp(48)));
    }
    private void buildMonitor(LinearLayout main){
        title(main,R.string.gaming_system_monitor);systemText=GamingUi.text(c,"",14,Color.WHITE,false);systemText.setPadding(dp(12),dp(12),dp(12),dp(12));main.addView(systemText);
        chart=new GamingUi.Chart(c);main.addView(chart,new LinearLayout.LayoutParams(-1,dp(96)));GamingUi.gap(main,12);
        main.addView(GamingUi.text(c,c.getString(R.string.gaming_frame_note),12,GamingBoosterUi.MUTED,false));GamingUi.gap(main,12);
        main.addView(GamingUi.button(c,c.getString(R.string.gaming_clean),false,actions::clean));GamingUi.gap(main,8);
        main.addView(GamingUi.button(c,c.getString(R.string.gaming_touch_lock),false,this::lock));GamingUi.gap(main,8);
        main.addView(GamingUi.button(c,c.getString(R.string.gaming_wifi),false,actions::internet));
    }
    private void buildDock(LinearLayout shell){
        LinearLayout dock=GamingUi.row(c);dock.setPadding(dp(4),0,dp(4),0);dock.setBackground(GamingBoosterUi.glass(c,0xc9000209,20));
        LinearLayout apps=GamingUi.row(c);
        for(String pkg:GamingPrefs.shortcuts(c))try{
            ImageView icon=new ImageView(c);icon.setImageDrawable(c.getPackageManager().getApplicationIcon(pkg));icon.setScaleType(ImageView.ScaleType.FIT_CENTER);icon.setPadding(dp(3),dp(6),dp(3),dp(6));
            icon.setContentDescription(c.getString(R.string.gaming_open_popup,GamingCatalog.label(c,pkg)));icon.setFocusable(true);icon.setOnClickListener(v->{closePanel();actions.shortcut(pkg);});apps.addView(icon,new LinearLayout.LayoutParams(0,dp(44),1));
        }catch(PackageManager.NameNotFoundException ignored){}
        if(apps.getChildCount()==0){TextView choose=GamingUi.text(c,c.getString(R.string.gaming_shortcuts),12,Color.WHITE,false);choose.setPadding(dp(8),0,0,0);choose.setGravity(Gravity.CENTER_VERTICAL);choose.setFocusable(true);choose.setOnClickListener(v->actions.chooseShortcuts());apps.addView(choose,new LinearLayout.LayoutParams(-1,dp(44)));}
        dock.addView(apps,new LinearLayout.LayoutParams(0,dp(44),1));
        dock.addView(iconButton("edit",R.string.gaming_shortcuts,actions::chooseShortcuts),new LinearLayout.LayoutParams(dp(36),dp(44)));
        View divider=new View(c);divider.setBackgroundColor(0x665e6370);dock.addView(divider,new LinearLayout.LayoutParams(dp(1),dp(22)));
        dock.addView(iconButton("more",R.string.gaming_booster_settings,()->{page=1;showPage();}),new LinearLayout.LayoutParams(dp(32),dp(44)));
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,dp(44));p.topMargin=dp(6);shell.addView(dock,p);
    }
    private void clearTelemetry(){volumeSlider=null;brightnessSlider=null;fpsText=null;ramText=null;cpuBar=null;gpuBar=null;chart=null;recordText=null;systemText=null;bypassText=null;}
    void closePanel() {
        boolean wasOpen=open; open=false; picker=null;
        remove(panel); panel=null; panelParams=null; content=null; clearTelemetry();
        if (handle != null) handle.setVisibility(visible && !captureHidden ? View.VISIBLE : View.GONE);
        if (hud != null) hud.setVisibility(visible && !captureHidden ? View.VISIBLE : View.GONE);
        if (wasOpen && visible && !captureHidden && autohide()) setHandleCollapsed(true);
        if (wasOpen) actions.panelChanged(false);
    }
    void update(String fps, String temperature, String battery, String wifi) {
        this.fps=fps; this.temperature=temperature; this.battery=battery; this.wifi=wifi;
        if(hud!=null)hud.update(fps,cpu,gpu,ram,temperature);
        if(volumeSlider!=null)volumeSlider.external(c.getSystemService(AudioManager.class).getStreamVolume(AudioManager.STREAM_MUSIC));
        if(brightnessSlider!=null)brightnessSlider.external(actions.brightnessLevel());
        if(fpsText!=null)fpsText.setText(fps);if(ramText!=null)ramText.setText(number(ram));
        if(cpuBar!=null)cpuBar.value(cpu);if(gpuBar!=null)gpuBar.value(gpu);
        if(bypassText!=null)bypassText.setText(bypassMessage(actions.bypassState()));
        if(systemText!=null)systemText.setText("FPS  "+fps+"\nCPU  "+number(cpu)+" %\nGPU  "+number(gpu)+" %\nRAM  "+number(ram)+" %\n"+c.getString(R.string.gaming_battery_temp)+"  "+temperature+"\n"+c.getString(R.string.gaming_battery_label)+"  "+battery+"   ·   "+wifi);
        if (recordText != null) recordText.setText(GamingRecordingService.recording ? R.string.gaming_stop_record : R.string.gaming_record);
    }
    void telemetry(int cpu,int gpu,int ram){this.cpu=cpu;this.gpu=gpu;this.ram=ram;update(fps,temperature,battery,wifi);}
    void sample(float value) { if (chart != null) chart.sample(value); }
    void showShortcutPicker(List<GamingCatalog.App> apps) {
        if (!open || content == null) return;
        picker=apps; clearTelemetry();
        LinearLayout list=GamingUi.column(c);
        list.addView(GamingUi.text(c, c.getString(R.string.gaming_shortcuts_summary), 12, GamingUi.MUTED, false));
        GamingUi.gap(list, 8);
        list.addView(GamingUi.button(c, c.getString(R.string.gaming_done), true, () -> { picker=null; restyle(); }));
        GamingUi.gap(list, 8);
        for (GamingCatalog.App app : apps) {
            boolean selected=GamingPrefs.shortcuts(c).contains(app.info.packageName);
            list.addView(GamingUi.button(c, (selected ? "✓  " : "")+app.label, selected,
                    () -> actions.toggleShortcut(app.info.packageName)));
            GamingUi.gap(list, 5);
        }
        content.removeAllViews(); content.addView(list);
    }
    void captureHidden(boolean hidden) {
        captureHidden=hidden;
        if (hidden) closePanel();
        if (handle != null) handle.setVisibility(visible && !hidden ? View.VISIBLE : View.INVISIBLE);
        if (hud != null) hud.setVisibility(visible && !hidden ? View.VISIBLE : View.INVISIBLE);
        if (hidden) removeDanmakuLayer();
    }
    private void lock() {
        closePanel(); unlock();
        FrameLayout veil=new FrameLayout(c); veil.setBackgroundColor(0x10000000);
        TextView instruction=GamingUi.text(c, c.getString(R.string.gaming_hold_unlock), 16, GamingUi.TEXT, true);
        instruction.setPadding(dp(18), dp(14), dp(18), dp(14)); instruction.setBackground(GamingUi.engineBackground(c, 240));
        veil.addView(instruction, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        veil.setOnTouchListener((v, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) { handler.postDelayed(unlock, 2000); instruction.setAlpha(.6f); }
            else if (event.getActionMasked() == MotionEvent.ACTION_UP || event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                handler.removeCallbacks(unlock); instruction.setAlpha(1);
            }
            return true;
        });
        veil.setContentDescription(c.getString(R.string.gaming_hold_unlock));
        WindowManager.LayoutParams p=params(-1, -1, false); p.gravity=Gravity.TOP | Gravity.LEFT;
        wm.addView(veil, p); touchLock=veil;
    }
    private void unlock() { handler.removeCallbacks(unlock); remove(touchLock); touchLock=null; }
    /** Shows one scrolling, non-interactive notification line; touches always pass through to the game. */
    void danmaku(CharSequence label, CharSequence message) {
        if (!visible || captureHidden || message == null || message.length() == 0) return;
        if (danmakuLayer == null && !addDanmakuLayer()) return;
        handler.removeCallbacks(removeDanmaku);
        long now = android.os.SystemClock.uptimeMillis();
        int lane = 0;
        for (int i = 1; i < danmakuFree.length; i++) if (danmakuFree[i] < danmakuFree[lane]) lane = i;
        long start = Math.max(now, danmakuFree[lane]);
        if (start - now > 6000 || danmakuActive >= 8) { if (danmakuActive == 0) scheduleDanmakuRemoval(); return; }
        int screenWidth = wm.getCurrentWindowMetrics().getBounds().width();
        TextView line = new TextView(c);
        line.setText(label == null || label.length() == 0 ? message : label + ": " + message);
        line.setTextColor(Color.WHITE);
        line.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 14);
        line.setSingleLine(true);
        line.setPadding(dp(12), dp(5), dp(12), dp(5));
        line.setBackground(GamingBoosterUi.glass(c, 0xc00b101b, 14));
        line.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
        int width = line.getMeasuredWidth();
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(width, FrameLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = lane * dp(34);
        danmakuLayer.addView(line, lp);
        line.setTranslationX(screenWidth);
        float pxPerMs = dp(110) / 1000f;
        danmakuFree[lane] = start + (long) ((width + dp(28)) / pxPerMs);
        danmakuActive++;
        line.animate().translationX(-width).setStartDelay(start - now)
                .setDuration((long) ((screenWidth + width) / pxPerMs))
                .setInterpolator(new android.view.animation.LinearInterpolator())
                .withEndAction(() -> danmakuDone(line)).start();
    }
    private boolean addDanmakuLayer() {
        FrameLayout layer = new FrameLayout(c);
        layer.setClipChildren(true);
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(WindowManager.LayoutParams.MATCH_PARENT,
                dp(34) * danmakuFree.length, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        p.setTitle("Hecker Game Space danmaku");
        p.gravity = Gravity.LEFT | Gravity.TOP;
        p.setFitInsetsTypes(0);
        p.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        Insets bars = wm.getCurrentWindowMetrics().getWindowInsets().getInsetsIgnoringVisibility(
                WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
        p.y = bars.top + dp(56);
        try { wm.addView(layer, p); danmakuLayer = layer; return true; }
        catch (RuntimeException e) { return false; }
    }
    private void danmakuDone(View line) {
        if (danmakuLayer != null) danmakuLayer.removeView(line);
        if (--danmakuActive <= 0) { danmakuActive = 0; scheduleDanmakuRemoval(); }
    }
    private void scheduleDanmakuRemoval() {
        handler.removeCallbacks(removeDanmaku);
        handler.postDelayed(removeDanmaku, 1500);
    }
    private void removeDanmakuLayer() {
        handler.removeCallbacks(removeDanmaku);
        FrameLayout layer = danmakuLayer;
        danmakuLayer = null; danmakuActive = 0;
        java.util.Arrays.fill(danmakuFree, 0L);
        if (layer == null) return;
        for (int i = 0; i < layer.getChildCount(); i++) layer.getChildAt(i).animate().cancel();
        remove(layer);
    }
    private void remove(View view) {
        if (view != null && view.isAttachedToWindow())
            try { wm.removeViewImmediate(view); } catch (IllegalArgumentException ignored) {}
    }
}
