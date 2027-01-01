package com.club.ui.menu;

import com.club.ui.Words;

import com.club.ClubClient;
import com.club.compat.Kbd;
import com.club.compat.Mtx;
import com.club.config.ClubConfig;
import com.club.ui.Axis;
import com.club.ui.ClubCanvas;
import com.club.ui.ClubPointer;
import com.club.ui.Color;
import com.club.ui.IconGlyph;
import com.club.ui.motion.Curves;
import com.club.ui.Ui;
import com.club.ui.hud.HudEditorScreen;
import com.club.ui.menu.MenuCatalog.Filter;
import com.club.ui.menu.MenuCatalog.Layout;
import com.club.ui.menu.MenuContent.ActionSetting;
import com.club.ui.menu.MenuContent.Module;
import com.club.ui.text.Align;
import com.club.ui.text.TextStyle;
import com.club.ui.text.Weight;
import com.club.ui.theme.ClubSurfaces;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.util.InputUtil;
import net.minecraft.text.Text;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static com.club.ui.menu.MenuType.*;
import static org.lwjgl.glfw.GLFW.*;

/** The module overview. Controls share the live descriptors used by module key bindings. */
public final class ClubMenuScreen extends Screen {
    static final int FIELD = 0x12F4F4FF, LINE = 0x29ECEEFF, RULE = 0x16ECEEFF;
    static final int TEXT = 0xFFF8F8FC, MUTED = 0xFFB8BDCF;
    static boolean stars() { return ClubConfig.get().constellation; }
    // Only the active paint pass interpolates colours. Other screens use the saved theme.
    private static float paintingSky = -1;
    static float skyWeight() { return paintingSky < 0 ? (stars()?1:0) : paintingSky; }
    static int menuColor(int sakura, int sky) {
        float t=skyWeight();
        return t==0?sakura:t==1?sky:Color.lerp(sakura,sky,t);
    }
    static int menuAccent() { return menuColor(0xFFFFB0CB,0xFFC5B7E5); }
    static int menuHover() { return menuColor(0x22FFCCDC,0x22D1C2FF); }
    static int menuSelection() { return menuColor(0x38FF90B6,0x38BEA6F5); }
    static final int WARN = 0xFFF0C58C;
    static final float ROW = 24;
    static final float FOOTER = 26;
    private static final float CATALOG_ROW = 18.8f, COLUMN_GAP = 13;
    private static final float CATEGORY_ICON_X = 8, CATEGORY_TEXT_X = CATEGORY_ICON_X + 6;
    private static final String THEME_KEYS = "← →";
    private static final Module APPEARANCE = new Module("Appearance","Menu effects",IconGlyph.CC_ADJUST,
            null,null,null,List.of());
    private Box brandBox, transferBox, mainSearch, legacyCap, themeHint, searchHint, appearanceBox;
    private final Box[] groupTitles = new Box[4];
    private Module particleModule, capModule;
    private long signalAt, leaveAt;
    private final com.club.ui.component.UiContextImpl headerUi = new com.club.ui.component.UiContextImpl();
    private final ClubPointer cursor = new ClubPointer();
    private final MenuMotion motion = new MenuMotion();
    private static final long TRAVEL = 180_000_000L;
    private long enterAt, exitAt;
    private boolean fromWorld;
    private boolean closing;
    private static ClubMenuScreen departing;

    /** An outgoing menu is paint-only. Minecraft owns input from the first exit frame. */
    public static void paintDeparture(DrawContext context) {
        ClubMenuScreen old = departing;
        if (old == null) return;
        var mc = net.minecraft.client.MinecraftClient.getInstance();
        if (System.nanoTime() >= old.exitAt || mc.currentScreen != null || mc.world == null
                || mc.getOverlay() != null || mc.options.hudHidden) {
            departing = null;
            return;
        }
        try {
            old.render(context, -1, -1, 0);
        } catch (RuntimeException error) {
            departing = null;
            com.club.ClubMod.LOGGER.warn("[Club] Exit transition stopped", error);
        }
    }
    private float enterOffset;

    private final MenuSearch search = new MenuSearch(), particleSearch = new MenuSearch();
    private ClubConfig catalogConfig;
    private MenuCatalog catalog;
    private final MenuDetails details = new MenuDetails(() -> openHud("sprint"));
    private final MenuList overview = new MenuList(), inspector = new MenuList();
    private final MenuCards cards = new MenuCards();

    private final Set<Integer> pressedKeys = new HashSet<>();


    private Module selected;
    private boolean particles, searchDrag, keyboardFocus, suppressSlash, dirty = true;
    private String focused;
    private Box frame, searchBox, backBox, exitBox, contextBox;
    private float padding, bodyTop, footerY;
    private int resultCount, columns;
    private java.util.List<Module> visibleModules = java.util.List.of();
    private MenuList.Entry activeSlider;
    private float scale, canvasW;
    private boolean pointerMoved;
    private boolean closeOnRelease;
    private final MenuNavigation.ShiftTap shiftTap = new MenuNavigation.ShiftTap();
    private DeferredShift deferredShift;
    private record DeferredShift(int code, boolean reserved, InputUtil.Key input) {}
    private boolean windowFocused;
    private MenuList scrolled;
    private String returnTarget;
    private float returnScroll;

    public ClubMenuScreen() { super(Text.literal("ClubClient")); }

    @Override protected void init() {
        if (closing) { dirty = true; return; }
        windowFocused = client.isWindowFocused();
        deferredShift = null;
        commitSlider();
        searchDrag = false;
        overview.releaseScrollbar();
        inspector.releaseScrollbar();
        ClubConfig cfg = ClubConfig.get();
        if (catalogConfig != cfg) {
            catalogConfig = cfg;
            catalog = new MenuCatalog(this::openParticles, this::openHud);
            for (Module m : catalog.matching(Filter.ALL,"")) {
                if(m.name().equals("Background FPS"))capModule=m;
                if(m.name().equals(MenuCatalog.PARTICLES))particleModule=m;
            }
            if (selected != null && selected != APPEARANCE) {
                String name = selected.name();
                selected = catalog.matching(Filter.ALL, name).stream()
                        .filter(module -> name.equals(module.name())).findFirst().orElse(null);
                details.select(selected);
            }
        }
        viewingItems = false;
        pressedKeys.clear();
        shiftTap.cancel();
        enter();
        fromWorld = true;
        if (departing != null) {
            long remaining = Math.max(0, departing.exitAt - System.nanoTime());
            departing = null;
            if (remaining > 0) enterAt -= remaining;
        }
        for (int key : new int[]{GLFW_KEY_LEFT_SHIFT, GLFW_KEY_RIGHT_SHIFT})
            if (matchesMenuKey(key, 0, 0) && Kbd.pressed(key)) pressedKeys.add(key);
        dirty = true;
        layout();
    }

    private void openHud(String id) { client.setScreen(new HudEditorScreen(this, id)); }

    private void openParticles() {
        returnTarget = nameId(MenuCatalog.PARTICLES);
        enter();
        returnScroll = overview.scrollOffset();
        particles = true;
        selected = null;
        details.select(null);
        focused = keyboardFocus ? "search" : null;
        particleSearch.clear();
        details.resetParticleGroup();
        inspector.resetScroll();
        dirty = true;
    }

    private void showDetails(Module module) {
        if (selected == module) { goBack(); return; }
        enter();
        if (catalogue()) {
            returnTarget = module==APPEARANCE ? "appearance" : nameId(module.name());
            returnScroll = overview.scrollOffset();
            // Cancel pending wheel travel before attaching the inspector to this row.
            overview.restoreScroll(returnScroll);
        }
        selected = module;
        details.select(module);
        var match = module==APPEARANCE || search.value().isBlank() ? null : MenuCatalog.matchedSetting(module, search.value());
        if (match != null) details.prepareMatch(match.target());
        inspector.resetScroll();
        focused = null;
        dirty = true;
        layout();
        if (keyboardFocus) focusControl(tabOrder().getFirst());
        if (match != null) {
            String target = match.target();
            if (inspector.entry(target) == null && inspector.entry(target + "/0") != null) target += "/0";
            if (inspector.canActivate(target)) {
                focusControl(target);
            }
        }
    }

    private void fadeBack() {
        if(!ClubConfig.get().animateMenu()){goBack();return;}
        if(leaveAt==0){endDrag();leaveAt=System.nanoTime()+105_000_000L;}
    }

    private void goBack() {
        leaveAt=0;

        enter();
        enterOffset = 0;
        endDrag();
        if (selected != null && !"Background FPS".equals(selected.name())) ClubConfig.save();
        String previous = particles ? MenuCatalog.PARTICLES : selected != null ? selected.name() : null;
        particles = false;
        selected = null;
        details.select(null);
        focused = returnTarget != null ? returnTarget : previous != null ? nameId(previous) : null;
        returnTarget = null;
        overview.restoreScroll(returnScroll);
        dirty = true;
        if (keyboardFocus) revealFocus();
    }

    private MenuSearch field() { return particles ? particleSearch : search; }

    private void enter() {
        leaveAt=0;
        fromWorld = false;
        scrolled = null;
        inspector.motion.reset();
        enterAt = System.nanoTime();
        enterOffset = ClubConfig.get().animateMenu()?1:0;
    }

    // One timeline in both directions. Reversing mid-entry retraces only the visible part.
    static float travel(float progress) { return 1f - Curves.DECELERATE.apply(progress); }

    @Override public void close() {
        if (closing) return;
        long now = System.nanoTime();
        long visible = !fromWorld || enterOffset == 0 || popover() ? TRAVEL : Math.clamp(now - enterAt, 0L, TRAVEL);
        exitAt = now + Math.round(visible * (125d/180d));
        closing = true;
        pointerMoved = false;
        commitSlider();
        details.releaseTest();
        departing = ClubConfig.get().animateMenu()?this:null;
        super.close();
    }

    private void animateEntry() {
        if (!closing && enterOffset == 0) return;
        long now = System.nanoTime();
        float progress = closing ? (exitAt-now)/125_000_000f : (now-enterAt)/(fromWorld?(float)TRAVEL:145_000_000f);
        float offset = travel(progress);
        if (offset != enterOffset) {
            enterOffset = offset;
            if (fromWorld || closing) dirty = true;
        }
    }
    private boolean catalogue() { return selected == null && !particles; }
    private boolean viewingItems;
    public com.club.modules.itemview.FlatItems.Preview itemPreview() {
        return selected != null && ("Hands".equals(selected.name()) || "Animations".equals(selected.name()))
                ? details.items : null;
    }
    private boolean popover() { return selected!=null; }
    private boolean catalogVisible() { return !particles; }

    private void layout() {
        if (!dirty) return;
        dirty = false;
        rebuild();
        if (focused != null && !closing) {
            focused = MenuNavigation.restore(tabOrder(), focused);
            if (keyboardFocus) scrollToFocus();
        }
    }

    private void rebuild() {
        float actualW=ClubCanvas.width(client);
        float px=Math.max(1,client.getWindow().getFramebufferHeight());
        float factor=Math.min(1.17f,Math.max(.912f,1080f/px));
        scale=ClubCanvas.scale(client)*Math.min(factor,actualW/338);
        canvasW=width/scale;
        float canvasH=height/scale;
        float w=Math.min(492,canvasW*.926f),h=Math.min(339,canvasH*.875f);
        float rise=(closing||fromWorld)?2.5f*enterOffset:0;
        frame=new Box((canvasW-w)*.5f,(canvasH-h)*.5f+rise,w,h);
        padding=w<414?9:10;
        float left=frame.x+padding,right=frame.right()-padding,inner=right-left;
        exitBox=new Box(right-71,frame.bottom()-26,71,26);
        float appearanceW=inner<400?22:81;
        appearanceBox=new Box(exitBox.x-appearanceW-5,exitBox.cy()-10,appearanceW,20);
        footerY=frame.bottom()-27;
        contextBox=null;
        float searchW=Math.min(138,inner*.34f);
        float transferW=inner<405?25:106;
        transferBox=new Box(right-transferW,frame.y+8.5f,transferW,21);
        searchBox=new Box(transferBox.x-7-searchW,transferBox.y,searchW,21);
        if(capModule!=null&&inner>405){
            legacyCap=new Box(searchBox.x-34,searchBox.y,29,21);
        }else legacyCap=null;
        mainSearch=searchBox;
        brandBox=new Box(left-2,frame.y+4,Math.min(96, (legacyCap==null?mainSearch.x:legacyCap.x)-left),30);
        bodyTop=frame.y+43;
        overview.begin(new Box(left,bodyTop,inner,footerY-bodyTop-4),true);
        buildOverview();
        if(particles) {
            float pw=Math.min(268,inner);
            float ph=Math.min(257,footerY-bodyTop-4);
            var anchor=overview.visibleBox(nameId(MenuCatalog.PARTICLES));
            contextBox=panelBy(anchor,pw,ph);
            backBox=popupClose();
            searchBox=new Box(contextBox.x+10,contextBox.y+32,contextBox.w-20,20);
            inspector.begin(new Box(contextBox.x+8,contextBox.y+56,contextBox.w-19,contextBox.h-88));
            details.buildCompactParticles(inspector,particleSearch.value(),inspector::resetScroll);
            inspector.finishRows(0,details.particleEnd(inspector));
            return;
        }
        particleSearch.clear();
        if(selected!=null)layoutPopover();
        else inspector.clear();
    }

    private Box panelBy(Box anchor,float width,float height){
        Box area=overview.bounds();
        float w=Math.min(width,area.w),h=Math.min(height,area.h);
        float x=frame.cx()-w/2,y=area.cy()-h/2;
        if(anchor!=null){
            boolean left=anchor.cx()<frame.cx();
            if(columns==2){
                float gap=6;
                w=Math.min(w,area.w/2+2);
                x=left?anchor.right()+gap:anchor.x-gap-w;
                y=anchor.cy()-17;
                if(itemPreview()!=null)y=area.y+1;
                if(selected!=null&&"Hitboxes".equals(selected.name()))y=Math.min(y,area.bottom()-166);
            } else {
                y=anchor.bottom()+2;
                if(y+h>area.bottom())y=anchor.y-h-2;
            }
        }
        return new Box(Math.clamp(x,area.x-4,area.right()-w+4),
                Math.clamp(y,area.y,Math.max(area.y,area.bottom()-h)),w,h);
    }

    private void layoutPopover() {
        String name=selected.name();
        Box anchor=overview.visibleBox(nameId(name));
        if(anchor==null&&overview.entry(nameId(name))!=null){
            overview.reveal(nameId(name));anchor=overview.visibleBox(nameId(name));
        }
        float preferred=switch(name) {
            case "Hands","Animations" -> 260;
            case "Screen Stretch" -> 153;
            case "Armor","Status Effects" -> 177;
            default -> 193;
        };
        contextBox=panelBy(anchor,preferred,details.popoverHeight());
        if(selected==APPEARANCE){
            var area=overview.bounds();
            contextBox=new Box(Math.clamp(appearanceBox.right()-contextBox.w,area.x,area.right()-contextBox.w),
                    area.bottom()-contextBox.h,contextBox.w,contextBox.h);
        }
        inspector.begin(new Box(contextBox.x+6,contextBox.y+29,contextBox.w-14,contextBox.h-34));
        details.buildCompact(inspector,this::fadeBack);
        inspector.finish();
    }

    private static String category(int group){
        return (Words.ru()?RU_GROUPS:EN_GROUPS)[group];
    }
    private static final String[] RU_GROUPS={"КАМЕРА И РУКИ","ИНТЕРФЕЙС","ИЗОБРАЖЕНИЕ","ИГРА"};
    private static final String[] EN_GROUPS={"CAMERA & HANDS","INTERFACE","VISUALS","GAMEPLAY"};

    private void buildOverview(){
        var area=overview.bounds();
        boolean searching=!search.value().isBlank();
        var all=catalog.matching(Filter.ALL,search.value());
        resultCount=all.size();
        var modules=new java.util.ArrayList<Module>();
        columns=area.w>=412?2:1;
        float colW=(area.w-(columns-1)*COLUMN_GAP)/columns;
        float pitch=CATALOG_ROW;
        float end=area.y;
        if(!searching){
            for(int g=0;g<4;g++) {
                int group=g;
                float colX=area.x+(g%columns)*(colW+COLUMN_GAP);
                float y=area.y+g/columns*135;
                groupTitles[g]=new Box(colX,y,colW,16);
                overview.add(null,groupTitles[g],(box,hover,focus)->{
                    String label=category(group);
                    float titleX=box.x()+(ClubConfig.get().showMenuDecorations()?CATEGORY_TEXT_X:6);
                    text(label,titleX,box.cy(),TITLE,7.65f,0xFFD1CDDC);
                    float mark=titleX+7+Ui.text().width(label,TITLE,7.65f);
                    Ui.renderer().gradient(mark,box.cy(),box.right()-mark-5,.55f,0,0x33FFFFFF,0x00FFFFFF,Axis.HORIZONTAL);
                },null);
                for(int j=0;j<6;j++){
                    String name=MenuCards.ORDER.get(g*6+j);
                    Module m=all.stream().filter(v->v.name().equals(name)).findFirst().orElse(null);
                    if(m==null)continue;
                    modules.add(m);
                    addRow(m,new Box(colX,y+16+j*pitch,colW,pitch));
                }
                end=Math.max(end,y+16+6*pitch);
            }
        }else{
            int i=0;
            for(var m:all){
                float x=area.x+(i%columns)*(colW+COLUMN_GAP);
                float y=area.y+(i/columns)*pitch;
                addRow(m,new Box(x,y,colW,pitch));
                modules.add(m);i++;end=Math.max(end,y+pitch);
            }
            if(all.isEmpty()){
                overview.add("catalog/show-all",new Box(area.cx()-85,area.cy()-15,170,30),(b,h,f)->{
                    center("No matches",b.cx(),b.cy()-6,TITLE,11,TEXT);
                    center("Show all modules",b.cx(),b.cy()+8,BODY,9,ClubMenuScreen.menuAccent());
                },this::clearSearch);
            }
        }
        visibleModules=List.copyOf(modules);
        overview.finishRows(0,end);
    }

    private void addRow(Module m,Box row){
        cards.add(overview,m,row,m==selected||particles&&m.name().equals(MenuCatalog.PARTICLES),()->activateModule(m),()->quick(m));
    }

    private void quick(Module m){
        if(m.name().equals("Fullbright")||m.name().equals("Toggle Sprint")){
            if(ClubConfig.readOnlyReason()!=null)return;
            details.beginBinding(m);
        } else if(!m.settings().isEmpty()&&m.settings().getLast() instanceof ActionSetting a){
            a.action().run();
            if(m.name().equals("Wear Alert"))signalAt=System.nanoTime();
        }
    }

    private void changeTheme(){
        if(ClubConfig.readOnlyReason()!=null)return;
        details.cancelBinding();
        ClubConfig.get().constellation=!stars();
        ClubConfig.save();
        dirty=true;
    }

    private void openTransfer() {
        catalog.matching(Filter.ALL,"").stream().filter(m->m.name().equals("Settings Transfer"))
                .findFirst().ifPresent(this::activateModule);
    }

    private void activateModule(Module module) {
        if(MenuCards.simple(module.name())){
            if(module.hasToggle()&&ClubConfig.readOnlyReason()==null) module.setEnabled(!module.enabled());
        } else if(MenuCatalog.direct(module)&&module.settings().getFirst() instanceof ActionSetting action){
            action.action().run();
        } else showDetails(module);
    }

    @Override public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        if(leaveAt!=0&&System.nanoTime()>=leaveAt)goBack();
        animateEntry();
        if (viewingItems && itemPreview()!=null) return;
        layout();
        Mtx.push(context);
        Mtx.scale(context, scale);
        Ui.beginFrame(context, scale);
        float savedSky=paintingSky;
        try {
            boolean animate=ClubConfig.get().animateMenu();
            motion.animate(animate);
            overview.motion.animate(animate);
            inspector.motion.animate(animate);
            motion.begin();
            paintingSky=motion.position("appearance/sky",stars()?1:0);
            float px = mouseX / scale, py = mouseY / scale;
            var renderer = Ui.renderer();
            boolean fade = (fromWorld || closing) && enterOffset > 0;
            if (fade) renderer.pushOpacity(1 - enterOffset);
            try {
                paint(context, pointerMoved ? px : -1, pointerMoved ? py : -1);
            } finally {
                if (fade) renderer.popOpacity();
            }
            if (!closing) cursor.paint(context, px, py, !popover() && searchBox != null && searchBox.contains(px, py)
                    && (field().value().isEmpty() || !MenuSearch.clearBox(searchBox).contains(px, py)));
        } finally {
            paintingSky=savedSky;
            Ui.endFrame();
            Mtx.pop(context);
            Ui.beginFrame(context);
        }
    }

    @Override public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {}

    private void paint(DrawContext context, float mouseX, float mouseY) {
        var r = Ui.renderer();
        // Both immediate and recorded renderers must sample the world before dimming the menu.
        if (ClubConfig.get().blurMenu()) r.backdrop(0, 0, canvasW, height / scale, 0, 1.85f, .99f);
        r.gradient(0, 0, canvasW + 2, height / scale + 2, 0, 0x34090C17, 0x40090C17, Axis.VERTICAL);
        ClubSurfaces.menuPanel(r, frame.x, frame.y, frame.w, frame.h, skyWeight());
        paintContents(context,mouseX,mouseY);
    }

    private void paintContents(DrawContext context,float mouseX,float mouseY){
        var r=Ui.renderer();
        float left=frame.x+padding,right=frame.right()-padding,cy=transferBox.cy();
        String focus=keyboardFocus?focused:null;
        float reveal=leaveAt!=0?Math.clamp((leaveAt-System.nanoTime())/105_000_000f,0f,1f):closing||fromWorld?1:1-enterOffset;
        float artStart=left+95;
        boolean decorated=ClubConfig.get().showMenuDecorations();
        if(decorated)cards.headerArt(context,artStart,cy,(legacyCap==null?mainSearch.x:legacyCap.x)-artStart,
                windowFocused && ClubConfig.get().animateMenu());
        boolean brandHot=catalogue() && (brandBox.contains(mouseX,mouseY)||"theme".equals(focus));
        float brandHover=motion.hover("theme",brandHot);
        float brandSize=17.6f+brandHover*.9f;
        if(decorated)MenuOrnaments.ORBIT.draw(context,left+8.8f,cy);
        cards.glyph(IconGlyph.LOGO,left+8.8f-brandSize*.5f,cy-brandSize*.5f,brandSize,Color.lerp(menuAccent(),TEXT,brandHover*.33f));
        if("theme".equals(focus))r.border(brandBox.x,brandBox.y,brandBox.w,brandBox.h,5,.65f,menuAccent());
        float brandX=left+22.5f;
        text("Club",brandX,cy,TITLE,15.2f,TEXT);
        text("Client",brandX+Ui.text().width("Club",TITLE,15.2f),cy,TITLE,15.2f,menuColor(0xFFFA9AB9,0xFFC5B7E5));
        r.rect(frame.x,frame.y+38,frame.w,.5f,RULE);
        boolean transferHot=transferBox.contains(mouseX,mouseY)||"transfer".equals(focus);
        float hover=motion.hover("transfer",transferHot);
        r.roundedRect(transferBox.x,transferBox.y,transferBox.w,transferBox.h,5.4f+5.1f*skyWeight(),Color.lerp(0x0BFFFFFF,0x24FFFFFF,hover));
        r.border(transferBox.x,transferBox.y,transferBox.w,transferBox.h,5.4f+5.1f*skyWeight(),.55f,"transfer".equals(focus)?ClubMenuScreen.menuAccent():LINE);
        cards.glyph(IconGlyph.CC_TRANSFER,transferBox.x+7,cy-5,10,transferHot?ClubMenuScreen.menuAccent():TEXT);
        if(transferBox.w>35)text(fit("Settings Transfer",BODY,8.35f,transferBox.w-24),transferBox.x+21,cy,BODY,8.35f,TEXT);
        if(legacyCap!=null){
            boolean hot=legacyCap.contains(mouseX,mouseY)||"cap".equals(focus);
            r.roundedRect(legacyCap.x,legacyCap.y,legacyCap.w,legacyCap.h,4,hot?ClubMenuScreen.menuHover():FIELD);
            center("FPS",legacyCap.cx(),cy,BODY,8,hot?ClubMenuScreen.menuAccent():TEXT);
        }
        Box global=mainSearch;
        search.paint(global,"Search modules",catalogue()&&"search".equals(focused),global.contains(mouseX,mouseY),motion);
        boolean hidden=contextBox!=null&&contextBox.contains(mouseX,mouseY);
        cards.pointer(hidden?-1:mouseX,hidden?-1:mouseY);
        overview.paint(hidden?-1:mouseX,hidden?-1:mouseY,catalogue()?focus:null);
        paintDividers(context);
        themeHint=searchHint=null;
        r.rect(left,footerY,right-left,.5f,RULE);
        paintExit(mouseX,mouseY);
        String warning=ClubConfig.saveWarning();
        Module m=cards.hinted()!=null?cards.hinted():selected;
        String inline=details.captureHint();
        if(inline==null&&selected!=null&&"Zoom".equals(selected.name()))inline=details.keyNotice();
        if(warning!=null||inline!=null){
            text(fit(warning!=null?warning:inline,BODY,8.7f,exitBox.x-left-4),left,exitBox.cy(),BODY,8.7f,warning!=null?WARN:ClubMenuScreen.menuAccent());
        } else if(brandHot){
            String hint=Words.ru()?(stars()?"Созвездие   ·   Сменить на «Сакуру»":"Сакура   ·   Сменить на «Созвездие»")
                    :(stars()?"Constellation   ·   Switch to Sakura":"Sakura   ·   Switch to Constellation");
            text(hint,left,exitBox.cy(),BODY,9,menuAccent());
        } else if(signalAt>0&&System.nanoTime()-signalAt<1_100_000_000L){
            text(Words.ru()?"Пробный сигнал износа":"Wear alert test",left,exitBox.cy(),BODY,9,ClubMenuScreen.menuAccent());
        } else if(particles) {
            text((Words.ru()?"Скрыто частиц · ":"Hidden particles · ")+ClubConfig.get().particles.hidden.size(),left,exitBox.cy(),BODY,9,MUTED);
        } else if(m!=null){
            float cx=left+5,mid=exitBox.cy();
            r.border(cx-3.5f,mid-3.5f,7,7,3.5f,.65f,ClubMenuScreen.menuAccent());
            r.circle(cx,mid-1.6f,.46f,ClubMenuScreen.menuAccent());r.rect(cx-.36f,mid-.3f,.72f,2,ClubMenuScreen.menuAccent());
            String label=Words.text(MenuCatalog.label(m));
            text(label,cx+9,mid,TITLE,8.6f,TEXT);
            float start=cx+14+Ui.text().width(label,TITLE,8.6f);
            String tip=MenuCards.tip(m);
            if(itemPreview()!=null)tip=Words.ru()?"Удерживайте H для просмотра в мире":"Hold H to view in the world";
            text(fit(tip,BODY,8.25f,exitBox.x-start-2),start,mid,BODY,8.25f,MUTED);
        }else paintHints(left);
        if(catalogue() && warning==null && inline==null && m==null && !brandHot
                && (signalAt==0||System.nanoTime()-signalAt>=1_100_000_000L)){
            boolean active=appearanceBox.contains(mouseX,mouseY)||"appearance".equals(focus);
            float hot=motion.hover("appearance",active);
            var b=appearanceBox;
            r.rect(b.right()+2,b.cy()-3.5f,.55f,7,0x23FFFFFF);
            r.roundedRect(b.x,b.y,b.w,b.h,5,Color.scaleAlpha(menuHover(),hot));
            if("appearance".equals(focus))r.border(b.x,b.y,b.w,b.h,5,.65f,menuAccent());
            int ink=Color.lerp(ClubConfig.get().menuLite?menuAccent():MUTED,TEXT,hot);
            cards.glyph(IconGlyph.CC_ADJUST,b.x+6,b.cy()-5,10,ink);
            if(b.w>25)text(Words.ru()?"Оформление":"Appearance",b.x+19,b.cy(),BODY,8.35f,ink);
        }
        if(contextBox!=null){
            r.pushOpacity(reveal);
            try { paintSettings(context,mouseX,mouseY,focus); } finally {r.popOpacity();}
        }
    }

    private void paintSettings(DrawContext context,float mouseX,float mouseY,String focus) {
        var r=Ui.renderer();
        ClubSurfaces.menuPopover(r,contextBox.x,contextBox.y,contextBox.w,contextBox.h,skyWeight());
        Module current=particles?particleModule:selected;
        cards.symbol(current,contextBox.x+9,contextBox.y+14,11.8f,ClubMenuScreen.menuAccent(),1);
        text(fit(MenuCatalog.label(current),TITLE,10.4f,contextBox.w-58),contextBox.x+25,contextBox.y+14,TITLE,10.4f,TEXT);
        Box b=popupClose();
        boolean focusedClose=particles?"back".equals(focus):"popup/close".equals(focus);
        float hot=motion.hover("popup/close",focusedClose||b.contains(mouseX,mouseY));
        r.roundedRect(b.cx()-7,b.cy()-7,14,14,4,Color.lerp(0x0FFFFFFF,ClubMenuScreen.menuHover(),hot));
        if(focusedClose)r.border(b.cx()-7,b.cy()-7,14,14,4,.65f,ClubMenuScreen.menuAccent());
        int ink=Color.lerp(MUTED,TEXT,hot);
        r.line(b.cx()-2.35f,b.cy()-2.35f,b.cx()+2.35f,b.cy()+2.35f,.83f,ink);
        r.line(b.cx()-2.35f,b.cy()+2.35f,b.cx()+2.35f,b.cy()-2.35f,.83f,ink);
        r.rect(contextBox.x+9,contextBox.y+26,contextBox.w-18,.5f,RULE);
        if(particles){
            particleSearch.paint(searchBox,"Find particle","search".equals(focused),searchBox.contains(mouseX,mouseY),motion);
            details.particleBar(contextBox,mouseX,mouseY,focus,false);
        }
        inspector.paint(mouseX,mouseY,focus);
        if(itemPreview()!=null)details.renderHands(context,inspector);
    }

    private Box popupClose(){return new Box(contextBox.right()-25,contextBox.y+3,22,22);}

    private void paintDividers(DrawContext context) {
        var r=Ui.renderer();
        Box area=overview.bounds();
        boolean grouped=search.value().isBlank() && ClubConfig.get().showMenuDecorations();
        if(columns==2){
            float x=frame.cx(), fade=Math.min(66,area.h()*.24f);
            float gap=grouped&&area.h()>200&&overview.scrollThumb()==null?16:0;
            float run=area.h()*.5f-fade-gap;
            r.gradient(x,area.y(),.55f,fade,0,0x00FFFFFF,0x22FFFFFF,Axis.VERTICAL);
            r.rect(x,area.y()+fade,.55f,run,0x22FFFFFF);
            r.rect(x,area.cy()+gap,.55f,run,0x22FFFFFF);
            r.gradient(x,area.bottom()-fade,.55f,fade,0,0x22FFFFFF,0x00FFFFFF,Axis.VERTICAL);
            if(gap>0)MenuOrnaments.CENTRE.draw(context,x+.275f,area.cy());
        }
        if(!grouped)return;
        // The list advances its wheel animation during paint. Use the resulting offset.
        for(Box title:groupTitles){
            float cy=title.cy()-overview.scrollOffset();
            if(cy-4<area.y()||cy+4>area.bottom())continue;
            float cx=title.x()+CATEGORY_ICON_X;
            float sky=skyWeight();
            if(sky>0){
                for(int step=-2;step<=2;step++){
                    float extent=2.2f-.72f*Math.abs(step);
                    r.rect(cx-extent,cy+step*.72f-.36f,extent*2,.76f,Color.scaleAlpha(0xFFC5B7E5,sky));
                }
            }
            if(sky<1)MenuOrnaments.BLOSSOM.draw(context,cx,cy);
            MenuOrnaments.RULE_END.draw(context,title.right()-18.5f,cy);
        }
    }

    private void paintHints(float left) {
        if ("search".equals(focused)) {
            if (resultCount > 0) shortcut(left, "Enter", Words.ru() ? "К результату" : "Select result");
        } else if (keyboardFocus && focused != null) {
            String hint = focused.startsWith("filter/") ? (Words.ru() ? "← →   Категория     Enter   К модулям" : "← →   Category     Enter   Modules")
                    : !focused.startsWith("name/") ? "Enter   Select"
                    : overview.entry(toggleId(focused.substring(5))) == null ? "Space / Enter   Open"
                    : "Arrows   Navigate     Space   Toggle     Enter   Open";
            float room = exitBox.x - left - 5;
            if (Ui.text().width(Words.text(hint), BODY, 9) > room) hint = "Enter   Select";
            text(hint, left, exitBox.cy(), BODY, 9, MUTED);
        } else {
            float pen = shortcut(left, "Tab", Words.ru() ? "Переход" : "Navigate");
            Ui.renderer().rect(pen-7,exitBox.cy()-3.5f,.55f,7,0x23FFFFFF);
            float start=pen;
            pen = shortcut(pen, "/", Words.ru() ? "Поиск" : "Search");
            searchHint=new Box(start-2,exitBox.cy()-10,pen-start-9,20);
            if(pen+65<appearanceBox.x) {
                Ui.renderer().rect(pen-7,exitBox.cy()-3.5f,.55f,7,0x23FFFFFF);
                float next=shortcut(pen,THEME_KEYS,Words.ru()?"Тема":"Theme");
                themeHint=new Box(pen-2,exitBox.cy()-10,next-pen-9,20);
            }
        }
    }

    private float shortcut(float x, String key, String title) {
        float width = THEME_KEYS.equals(key) ? 22 : Math.max(14, Ui.text().width(key, BODY, 7.8f) + 8);
        float end = x + width + 5 + Ui.text().width(title, BODY, 8.35f);
        if (end > exitBox.x - 5) return exitBox.x;
        keycap(new Box(x, exitBox.cy() - 6, width, 12), key, false);
        text(title, x + width + 5, exitBox.cy(), BODY, 8.35f, MUTED);
        return end + 14;
    }

    static void keycap(Box key, String label, boolean hot) {
        var r = Ui.renderer();
        r.gradient(key.x, key.y, key.w, key.h, 3.5f, hot ? ClubMenuScreen.menuHover() : 0x17F4F4FF,
                hot ? 0x17FFCCDC : 0x0AF4F4FF, Axis.VERTICAL);
        r.border(key.x, key.y, key.w, key.h, 3.5f, .5f, hot ? 0x51FFC8DD : 0x20ECEEFF);
        if (THEME_KEYS.equals(label)) {
            // The compact typeface lacks the left-arrow glyph. Draw a symmetric pair.
            for (int direction = -1; direction <= 1; direction += 2) {
                float tip = key.cx() + direction * 7.3f;
                float tail = key.cx() + direction * 1.15f;
                float y = key.cy();
                r.line(tail, y, tip, y, .87f, MUTED);
                r.line(tip - direction * 2.45f, y - 2.3f, tip, y, .87f, MUTED);
                r.line(tip - direction * 2.45f, y + 2.3f, tip, y, .87f, MUTED);
            }
        } else center(label, key.cx(), key.cy(), BODY, 7.8f, TEXT);
    }

    private void paintExit(float mouseX, float mouseY) {
        String action = catalogue() ? ("search".equals(focused) ? "Exit search" : "Back to game") : details.capturing() ? "Cancel" : "Modules";
        float textWidth = Ui.text().width(Words.text(action), BODY, 8.7f);
        Box key = new Box(exitBox.right() - textWidth - 30, exitBox.cy() - 6, 23, 12);
        boolean hot = exitBox.contains(mouseX, mouseY);
        var r = Ui.renderer();
        keycap(key, "Esc", hot);
        if (keyboardFocus && "exit".equals(focused))
            r.border(exitBox.x, exitBox.y, exitBox.w, exitBox.h, 6, .75f, ClubMenuScreen.menuAccent());
        text(action, key.right() + 6, key.cy(), BODY, 8.7f, hot ? ClubMenuScreen.menuAccent() : TEXT);
    }

    private void button(Box b, String title, String id, float mx, float my) {
        boolean hover = b.contains(mx, my), focus = keyboardFocus && id.equals(focused);
        if (focus) Ui.renderer().border(b.x, b.y, b.w, b.h, 5, 1, ClubMenuScreen.menuAccent());
        center(title, b.cx() + 4, b.cy(), BODY, 9.5f, hover || focus ? ClubMenuScreen.menuAccent() : TEXT);
    }

    static void state(Box b, String label, boolean on) {
        var chip = new Box(b.right() - 42, b.cy() - 9, 33, 18);
        var r = Ui.renderer();
        r.roundedRect(chip.x, chip.y, chip.w, chip.h, 5, on ? ClubMenuScreen.menuSelection() : FIELD);
        if (!on) r.border(chip.x, chip.y, chip.w, chip.h, 5, .6f, RULE);
        center(label, chip.cx(), chip.cy(), BODY, 11, on ? TEXT : MUTED);
    }

    static void chevron(float x, float y, int c) {
        Ui.renderer().line(x - 2, y - 3, x + 1, y, 1, c);
        Ui.renderer().line(x + 1, y, x - 2, y + 3, 1, c);
    }

    static void checkMark(float x, float y, int color) {
        Ui.renderer().line(x - 3, y, x - 1, y + 2, .8f, color);
        Ui.renderer().line(x - 1, y + 2, x + 2, y - 2, .8f, color);
    }

    private static void chevronBack(float x, float y, int color) {
        Ui.renderer().line(x + 2, y - 3, x - 1, y, 1, color);
        Ui.renderer().line(x - 1, y, x + 2, y + 3, 1, color);
    }

    static String fit(String value, Weight weight, float size, float width) {
        value = Words.text(value);
        if (width <= 0) return "";
        if (Ui.text().width(value, weight, size) <= width) return value;
        int end = value.length();
        while (end > 0) {
            end = value.offsetByCodePoints(end, -1);
            String candidate = value.substring(0, end) + "…";
            if (Ui.text().width(candidate, weight, size) <= width) return candidate;
        }
        return "";
    }

    static void text(String s, float x, float cy, Weight weight, float size, int color) {
        draw(s, x, cy, weight, size, color, Align.LEFT);
    }

    static void center(String s, float x, float cy, Weight weight, float size, int color) {
        draw(s, x, cy, weight, size, color, Align.CENTER);
    }

    static void right(String s, float x, float cy, Weight weight, float size, int color) {
        draw(s, x, cy, weight, size, color, Align.RIGHT);
    }

    private static void draw(String s, float x, float cy, Weight weight, float size, int color, Align align) {
        drawLiteral(Words.text(s), x, cy, weight, size, color, align);
    }

    static void drawLiteral(String s, float x, float cy, Weight weight, float size, int color, Align align) {
        // Centre around the visible capitals, using the same baseline as the HUD.
        float top = cy + .35f * size - Ui.text().ascent(weight, size);
        Ui.text().draw(s, x, top, TextStyle.of(weight, size, Color.scaleAlpha(color, Ui.renderer().currentOpacity())).align(align));
    }

    private boolean click(double mouseX, double mouseY, int button) {
        if (closing || closeOnRelease || viewingItems) return true;
        if (activeSlider != null || searchDrag || overview.dragging() || inspector.dragging()) return true;
        layout();
        shiftTap.cancel();
        scrolled = null;
        deferredShift = null;
        pointerMoved = true;
        details.commitNumber();
        double x = mouseX / scale, y = mouseY / scale;
        keyboardFocus = false;
        if(leaveAt!=0){goBack();layout();}
        if(contextBox!=null&&!contextBox.contains(x,y)){
            if(button==0 && exitBox.contains(x,y)){if(details.capturing())details.cancelBinding();else fadeBack();return true;}
            if(selected==APPEARANCE && (appearanceBox.contains(x,y) || button==1 && brandBox.contains(x,y))){
                fadeBack();return true;
            }
            boolean repeat=selected!=null && overview.visibleBox(nameId(selected.name()))!=null
                    && overview.visibleBox(nameId(selected.name())).contains(x,y);
            boolean sameParticle=particles && overview.visibleBox(nameId(MenuCatalog.PARTICLES))!=null
                    && overview.visibleBox(nameId(MenuCatalog.PARTICLES)).contains(x,y);
            var prior=overview.at(x,y);
            goBack();layout();
            if(sameParticle||(repeat&&prior!=null&&prior.id().startsWith("name/")))return true;
        }
        if(catalogue() && (button==1 && brandBox.contains(x,y) || button==0 && appearanceBox.contains(x,y))){
            details.cancelBinding();showDetails(APPEARANCE);return true;
        }
        if (button == 0) {
            if (contextBox!=null && popupClose().contains(x,y)) {fadeBack();return true;}
            if (catalogue() && (brandBox.contains(x,y) || themeHint!=null && themeHint.contains(x,y))) {
                changeTheme();return true;
            }
            if (catalogue() && transferBox.contains(x,y)) {details.cancelBinding();openTransfer();return true;}
            if (catalogue() && legacyCap!=null && legacyCap.contains(x,y)) {showDetails(capModule);return true;}
            if (particles && details.particleBar(contextBox,(float)x,(float)y,null,true)){
                dirty=true;focused=null;return true;
            }
            if (catalogue() && exitBox.contains(x, y)) {
                if ("search".equals(focused)) exit();
                else closeOnRelease = true;
                return true;
            }
            if (!catalogVisible() && backBox.contains(x, y)) { goBack(); return true; }
            if (catalogue() && searchHint!=null && searchHint.contains(x,y)) {
                endDrag();
                focusControl("search");
                return true;
            }
            if (!popover() && searchBox != null && searchBox.contains(x, y)) {
                details.cancelBinding();
                focused = "search";
                if (!field().value().isEmpty() && MenuSearch.clearBox(searchBox).contains(x, y)) {
                    clearSearch();
                    return true;
                }
                field().click(searchBox, x, shiftDown());
                searchDrag = true;
                return true;
            }
        }
        focused = null;
        if (button == 0) {
            if (inspector.pressScrollbar(x, y)) scrolled = inspector;
            else if (catalogue() && overview.pressScrollbar(x, y)) scrolled = overview;
            if (scrolled != null) return true;
        }
        var hit = inspector.at(x, y);
        if (hit == null && catalogue()) hit = overview.at(x, y);
        if (details.capturing() && (hit == null || !hit.id().equals("details/key"))) {
            details.cancelBinding();
            dirty = true;
        }
        if(button==1 && hit!=null && hit.id().startsWith("name/")) {
            for(Module m:visibleModules)if(hit.id().equals(nameId(m.name()))){
                if(MenuCards.shortcut(m.name())!=null)quick(m);
                else if(!MenuCards.simple(m.name()))activateModule(m);
                dirty=true;return true;
            }
        }
        boolean opensSettings = button == 1 && hit != null && (hit.id().startsWith("name/") || hit.id().startsWith("arrow/"));
        if (hit != null && (button == 0 || opensSettings)) {
            focused = hit.id().equals("catalog/inspect") ? overview.firstTarget() : MenuNavigation.anchor(hit.id());
            if(hit.id().equals("preview/scene"))details.grab(hit.box(),x,y);
            if (hit.drag() != null) {
                activeSlider = hit;
                moveSlider(x);
            } else hit.action().run();
            dirty = true;
            return true;
        }
        return true;
    }

    private boolean drag(double mx, double my, int button) {
        if (closing) return true;
        if (button != 0) return false;
        if(details.moveHand(mx/scale,my/scale))return true;
        if (overview.dragScrollbar(my / scale) || inspector.dragScrollbar(my / scale)) return true;
        if (searchDrag) {
            field().drag(searchBox, mx / scale);
            return true;
        }
        if (activeSlider == null) return false;
        moveSlider(mx / scale);
        return true;
    }

    private void moveSlider(double x) {
        Box b = activeSlider.box();
        activeSlider.drag().accept((float) x - b.x);
    }

    private boolean release(int button) {
        details.releaseHand();
        if (closing) return true;
        if (button != 0) return false;
        if (closeOnRelease) {
            closeOnRelease = false;
            close();
            return true;
        }
        searchDrag = false;
        details.releaseTest();
        if (overview.releaseScrollbar() | inspector.releaseScrollbar()) return true;
        if (activeSlider == null) return false;
        commitSlider();
        return true;
    }

    private void commitSlider() {
        if (activeSlider == null) return;
        if (activeSlider.id().startsWith("setting/")) ClubConfig.save();
        activeSlider = null;
    }

    private boolean endDrag() {
        details.releaseHand();
        boolean dragging = activeSlider != null || searchDrag;
        searchDrag = false;
        commitSlider();
        details.releaseTest();
        boolean scrollbar = overview.releaseScrollbar() | inspector.releaseScrollbar();
        return dragging || scrollbar;
    }

    private void exit() {
        if (catalogue() && "search".equals(focused)) { focused = null; keyboardFocus = false; }
        else if(catalogue()&&!search.value().isBlank()){clearSearch();focused=null;}
        else if (catalogue()) close();
        else fadeBack();
    }

    private boolean press(int key, int scan, int mods) {
        if (closing || closeOnRelease) return true;
        if(details.numberKey(key))return true;
        if (viewingItems) {
            if (key == GLFW_KEY_ESCAPE || key == GLFW_KEY_TAB) viewingItems=false;
            return true;
        }
        layout();
        boolean repeat = !pressedKeys.add(key);
        boolean menuKey = matchesMenuKey(key, scan, mods);
        if (!menuKey && key == GLFW_KEY_H && mods == 0 && itemPreview()!=null) {
            endDrag();
            viewingItems=true;
            return true;
        }
        boolean shift = key == GLFW_KEY_LEFT_SHIFT || key == GLFW_KEY_RIGHT_SHIFT;
        boolean menuShift = menuKey && shift;
        if (!repeat) {
            deferredShift = null;
            shiftTap.press(key, menuShift && !pressedKeys.contains(GLFW_KEY_TAB) && !details.capturing());
        }
        if (key == GLFW_KEY_TAB) {
            shiftTap.cancel();
            deferredShift = null;
            if (!repeat) {
                endDrag();
                if (details.capturing()) {
                    details.cancelBinding();
                    dirty = true;
                }
                cycle((mods & GLFW_MOD_SHIFT) != 0 ? -1 : 1);
            }
            return true;
        }
        if (details.capturing()) {
            if (!repeat) {
                // A Shift tap may bind Shift. Wait for key-up so Shift+Tab never edits a binding.
                if (shift) deferredShift = new DeferredShift(key, menuKey, inputKey(key, scan, mods));
                else {
                    details.capture(key, menuKey, inputKey(key, scan, mods));
                    dirty = true;
                }
            }
            return true;
        }
        if (menuShift) return true;
        if (menuKey && (key >= GLFW_KEY_F1 || !"search".equals(focused))) {
            if (!repeat) {
                ClubClient.consumeMenuKeyPress();
                close();
            }
            return true;
        }
        if (key == GLFW_KEY_ESCAPE) {
            if (repeat) return true;
            if (endDrag()) return true;
            if ("search".equals(focused)) { if(!field().value().isBlank())clearSearch();focused = null; keyboardFocus = false; return true; }
            String dismissed = details.dismissChoice();
            if (dismissed != null) {
                focused = dismissed;
                dirty = true;
                revealFocus();
            }
            else exit();
            return true;
        }
        if (key == GLFW_KEY_SLASH && !popover() && !"search".equals(focused) && searchBox != null) {
            endDrag();
            focusControl("search");
            suppressSlash = true;
            return true;
        }
        if (activeSlider != null || overview.dragging() || inspector.dragging()) return true;
        if ("search".equals(focused)) {
            if ((key == GLFW_KEY_ENTER || key == GLFW_KEY_KP_ENTER || key == GLFW_KEY_DOWN) && !repeat) {
                String first = (particles ? inspector : overview).firstTarget();
                if(first!=null){
                    focusControl(first);
                    if(!particles&&key!=GLFW_KEY_DOWN){
                        var e=overview.entry(first);
                        if(e!=null&&e.action()!=null){e.action().run();dirty=true;}
                    }
                }
                return true;
            }
            if (key == GLFW_KEY_UP) { cycle(-1); return true; }
            String before = field().value();
            boolean handled = field().key(key, mods, client.keyboard);
            if (!before.equals(field().value())) changedQuery();
            return handled;
        }
        if(catalogue() && (!keyboardFocus || focused==null) && mods==0
                && (key==GLFW_KEY_LEFT || key==GLFW_KEY_RIGHT)) {
            if(!repeat)changeTheme();
            return true;
        }
        if (focused == null) return false;
        boolean activate = key == GLFW_KEY_ENTER || key == GLFW_KEY_KP_ENTER || key == GLFW_KEY_SPACE;
        if (activate && (repeat || !keyboardFocus)) return true;
        if (activate && focused.equals("back")) { goBack(); return true; }
        if (activate && focused.equals("popup/close")) { goBack(); return true; }
        if (activate && focused.equals("exit")) { exit(); return true; }
        if(activate&&"theme".equals(focused)){changeTheme();return true;}
        if(activate&&"appearance".equals(focused)){showDetails(APPEARANCE);return true;}
        if(activate&&"transfer".equals(focused)){openTransfer();return true;}
        if(activate&&"cap".equals(focused)&&capModule!=null){showDetails(capModule);return true;}
        if(activate&&particles&&details.barAction(focused)){dirty=true;return true;}
        var entry = focusedEntry();
        if (catalogue() && focused.startsWith("name/")) {
            if (key == GLFW_KEY_SPACE) {
                var toggle = overview.entry(toggleId(focused.substring(5)));
                if (toggle != null) {
                    if (toggle.action() != null) { toggle.action().run(); dirty = true; }
                }
                else if (entry != null && entry.action() != null) entry.action().run();
                return true;
            }
            if (key == GLFW_KEY_UP || key == GLFW_KEY_DOWN || key == GLFW_KEY_LEFT || key == GLFW_KEY_RIGHT) {
                moveInGrid(key);
                return true;
            }
        }
        if ((key == GLFW_KEY_LEFT || key == GLFW_KEY_RIGHT) && entry != null && entry.step() != null) {
            focusControl(entry.id());
            entry.step().accept(key == GLFW_KEY_RIGHT ? 1 : -1);
            dirty = true;
            return true;
        }
        if ((key == GLFW_KEY_HOME || key == GLFW_KEY_END) && entry != null && entry.drag() != null) {
            focusControl(entry.id());
            entry.drag().accept(key == GLFW_KEY_HOME ? 0f : entry.box().w());
            if (entry.id().startsWith("setting/")) ClubConfig.save();
            dirty = true;
            return true;
        }
        if (key == GLFW_KEY_DOWN || key == GLFW_KEY_UP) {
            cycle(key == GLFW_KEY_DOWN ? 1 : -1);
            return true;
        }
        if (activate && entry != null && entry.action() != null) {
            entry.action().run();
            dirty = true;
            if (client.currentScreen == this) revealFocus();
            return true;
        }
        return false;
    }

    private void moveInGrid(int key) {
        String name = focused.substring(focused.indexOf('/') + 1);
        for (int i = 0; i < visibleModules.size(); i++) {
            if (!visibleModules.get(i).name().equals(name)) continue;
            int next = switch (key) {
                case GLFW_KEY_DOWN -> i + columns;
                case GLFW_KEY_UP -> i - columns;
                case GLFW_KEY_LEFT -> i % columns == 0 ? i : i - 1;
                default -> i % columns == columns - 1 ? i : i + 1;
            };
            if(search.value().isBlank()&&columns==2){
                next=switch(key){
                    case GLFW_KEY_DOWN -> i%6==5?i+7:i+1;
                    case GLFW_KEY_UP -> i%6==0?i-7:i-1;
                    case GLFW_KEY_LEFT -> i%12>=6?i-6:i;
                    default -> i%12<6?i+6:i;
                };
            }
            if(next<0) focusControl("search");
            else if (next < visibleModules.size()) focusControl(nameId(visibleModules.get(next).name()));
            else focusControl(focused);
            return;
        }
    }

    private MenuList.Entry focusedEntry() {
        var hit = inspector.entry(focused);
        return hit != null || !catalogue() ? hit : overview.entry(focused);
    }

    private List<String> tabOrder() {
        if(popover())return MenuNavigation.order(MenuNavigation.Page.POPOVER,"",false,List.of(),inspector.targets());
        var stops=new java.util.ArrayList<String>();
        stops.add("search");
        if(particles){
            stops.addAll(details.barTargets());stops.addAll(inspector.targets());stops.add("back");
        }else{
            if(legacyCap!=null)stops.add("cap");
            stops.add("theme");stops.add("appearance");stops.add("transfer");stops.addAll(overview.targets());stops.add("exit");
        }
        return stops;
    }

    private void cycle(int direction) {
        layout();
        String visible = scrolled == null ? null : scrolled.visibleTarget(direction);
        focusControl(visible != null ? visible : MenuNavigation.next(tabOrder(), focused, direction));
    }

    private void focusControl(String id) {
        if (id == null) return;
        focused = id;
        keyboardFocus = true;
        pointerMoved = false;
        scrolled = null;
        revealFocus();
    }

    private void revealFocus() {
        layout();
        scrollToFocus();
    }

    private void scrollToFocus() {
        if (inspector.entry(focused) != null) inspector.reveal(focused);
        else if (!popover()) overview.reveal(focused);
    }

    private void changedQuery() {
        scrolled = null;
        if (particles) inspector.resetScroll();
        else overview.resetScroll();
        dirty = true;
    }

    private void clearSearch() {
        field().clear();
        focused = "search";
        changedQuery();
    }

    private boolean type(String s) {
        if(details.numberInput(s))return true;
        if (closing) return true;
        if (suppressSlash) {
            suppressSlash = false;
            if (s.equals("/")) return true;
        }
        if (details.capturing()) return true;
        if (!"search".equals(focused)) return false;
        if (field().typed(s)) changedQuery();
        return true;
    }

    private boolean releasedKey(int key) {
        pressedKeys.remove(key);
        if (key == GLFW_KEY_H && viewingItems) { viewingItems=false; return true; }
        if (deferredShift != null && deferredShift.code() == key) {
            if (details.capturing()) {
                details.capture(key, deferredShift.reserved(), deferredShift.input());
                dirty = true;
            }
            deferredShift = null;
            return true;
        }
        if (shiftTap.release(key) && !closing) {
            ClubClient.consumeMenuKeyPress();
            close();
            return true;
        }
        if (key == GLFW_KEY_SLASH) suppressSlash = false;
        if (key == GLFW_KEY_SPACE || key == GLFW_KEY_ENTER || key == GLFW_KEY_KP_ENTER) details.releaseTest();
        return false;
    }

    @Override public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if (closing || overview.dragging() || inspector.dragging()) return true;
        layout();
        if (activeSlider == null && !searchDrag && !details.capturing()) {
            double px = x / scale, py = y / scale;
            MenuList moved = inspector.scroll(px, py, vertical) ? inspector
                    : catalogue() && overview.scroll(px, py, vertical) ? overview : null;
            if (moved != null) {
                shiftTap.cancel();
                pointerMoved = true;
                keyboardFocus = false;
                if (!"search".equals(focused)) focused = null;
                scrolled = moved;
            }
        }
        return true;
    }

    @Override public void mouseMoved(double mouseX, double mouseY) {
        if (closing) return;
        pointerMoved = true;
    }

    @Override public void tick() {
        if (closing) return;
        boolean focusedNow = client.isWindowFocused();
        if (windowFocused && !focusedNow) {
            closeOnRelease = false;
            endDrag();
            shiftTap.cancel();
            deferredShift = null;
            if (details.capturing()) {
                details.cancelBinding();
                dirty = true;
            }
            viewingItems = false;
            pressedKeys.clear();
            suppressSlash = false;
        }
        windowFocused = focusedNow;
        if (details.tick()) dirty = true;
    }

    @Override public void removed() {
        details.releaseHand();details.commitNumber();
        closeOnRelease = false;
        shiftTap.cancel();
        deferredShift = null;
        cursor.release();
        commitSlider();
        details.releaseTest();
        overview.releaseScrollbar();
        inspector.releaseScrollbar();
        viewingItems = false;
        pressedKeys.clear();
        suppressSlash = false;
        searchDrag = false;
    }

    @Override public boolean shouldCloseOnEsc() { return false; }
    @Override public boolean shouldPause() { return false; }

    // Harness coordinates go through the same targets as real input.
    public double[] controlPoint(String id) {
        layout();
        if ("back".equals(id)) return catalogVisible() ? null : backBox.toMc(scale);
        if ("exit".equals(id)) return catalogue() ? exitBox.toMc(scale) : null;
        if ("search".equals(id)) return searchBox == null ? null : searchBox.toMc(scale);
        if ("popup/close".equals(id)) return contextBox == null ? null : popupClose().toMc(scale);
        if ("scrollbar".equals(id)) {
            var thumb = overview.scrollThumb();
            return thumb == null ? null : thumb.toMc(scale);
        }
        if ("theme".equals(id))return brandBox.toMc(scale);
        if ("appearance".equals(id))return appearanceBox.toMc(scale);
        if ("transfer".equals(id)||"name/Settings Transfer".equals(id))return transferBox.toMc(scale);
        if ("cap".equals(id))return legacyCap==null?null:legacyCap.toMc(scale);
        if (particles) {
            var bar=details.barBox(contextBox,id);
            if(bar!=null)return bar.toMc(scale);
        }
        var b = inspector.visibleBox(id);
        if (b == null) b = overview.visibleBox(id);
        if (b == null && id.startsWith("toggle/") && (id.endsWith("/on") || id.endsWith("/off"))) {
            String switchId = id.substring(0, id.lastIndexOf('/'));
            b = inspector.visibleBox(switchId);
            if (b == null) b = overview.visibleBox(switchId);
        }
        return b == null ? null : b.toMc(scale);
    }

    public String selectedModuleName() { return selected == null ? null : selected.name(); }
    public int displayedModuleCount() { layout(); return catalogue() ? resultCount : 0; }
    public java.util.Set<String> catalogKeys() {
        return catalog.matching(Filter.ALL, "").stream().map(Module::name).collect(java.util.stream.Collectors.toSet());
    }
    public boolean detailFits() { layout(); return inspector.scrollThumb() == null; }
    public float catalogScroll() { return overview.scrollOffset(); }
    public boolean showsFocusRing() { return keyboardFocus && focused != null; }
    public boolean canActivateControl(String id) { layout(); return inspector.canActivate(id) || overview.canActivate(id); }

    static String nameId(String module) { return "name/" + module; }
    static String toggleId(String module) { return "toggle/" + module; }
    static String toggleId(String module, boolean on) { return "toggle/" + module + (on ? "/on" : "/off"); }
    private static String filterId(Filter tab) { return "filter/" + tab.name(); }

    //? if <1.21.9 {
    @Override public boolean mouseClicked(double x, double y, int b) {
        return click(x, y, b) || super.mouseClicked(x, y, b);
    }
    @Override public boolean mouseReleased(double x, double y, int b) {
        return release(b) || super.mouseReleased(x, y, b);
    }
    @Override public boolean mouseDragged(double x, double y, int b, double dx, double dy) {
        return drag(x, y, b) || super.mouseDragged(x, y, b, dx, dy);
    }
    @Override public boolean keyPressed(int key, int scan, int mods) {
        return press(key, scan, mods) || super.keyPressed(key, scan, mods);
    }
    @Override public boolean keyReleased(int key, int scan, int mods) {
        return releasedKey(key) || super.keyReleased(key, scan, mods);
    }
    @Override public boolean charTyped(char c, int mods) {
        return type(String.valueOf(c)) || super.charTyped(c, mods);
    }
    private static boolean matchesMenuKey(int key, int scan, int mods) {
        return ClubClient.openMenuKey.matchesKey(key, scan);
    }
    private static InputUtil.Key inputKey(int key, int scan, int mods) { return InputUtil.fromKeyCode(key, scan); }
    private boolean shiftDown() { return hasShiftDown(); }
    //?} else {
    /*@Override public boolean mouseClicked(net.minecraft.client.gui.Click c, boolean doubled) {
        return click(c.x(), c.y(), c.button()) || super.mouseClicked(c, doubled);
    }
    @Override public boolean mouseReleased(net.minecraft.client.gui.Click c) {
        return release(c.button()) || super.mouseReleased(c);
    }
    @Override public boolean mouseDragged(net.minecraft.client.gui.Click c, double dx, double dy) {
        return drag(c.x(), c.y(), c.button()) || super.mouseDragged(c, dx, dy);
    }
    @Override public boolean keyPressed(net.minecraft.client.input.KeyInput input) {
        return press(input.key(), input.scancode(), input.modifiers()) || super.keyPressed(input);
    }
    @Override public boolean keyReleased(net.minecraft.client.input.KeyInput input) {
        return releasedKey(input.key()) || super.keyReleased(input);
    }
    @Override public boolean charTyped(net.minecraft.client.input.CharInput input) {
        return type(Character.toString(input.codepoint())) || super.charTyped(input);
    }
    private static boolean matchesMenuKey(int key, int scan, int mods) {
        return ClubClient.openMenuKey.matchesKey(new net.minecraft.client.input.KeyInput(key, scan, mods));
    }
    private static InputUtil.Key inputKey(int key, int scan, int mods) {
        return InputUtil.fromKeyCode(new net.minecraft.client.input.KeyInput(key, scan, mods));
    }
    private boolean shiftDown() {
        var window = client.getWindow();
        return InputUtil.isKeyPressed(window, GLFW_KEY_LEFT_SHIFT) || InputUtil.isKeyPressed(window, GLFW_KEY_RIGHT_SHIFT);
    }*/
    //?}

    record Box(float x, float y, float w, float h) {
        boolean contains(double px, double py) { return px >= x && px < right() && py >= y && py < bottom(); }
        float right() { return x + w; }
        float bottom() { return y + h; }
        float cx() { return x + w / 2; }
        float cy() { return y + h / 2; }
        Box shifted(float dy) { return new Box(x, y + dy, w, h); }
        double[] toMc(float scale) { return new double[]{cx() * scale, cy() * scale}; }
    }
}
