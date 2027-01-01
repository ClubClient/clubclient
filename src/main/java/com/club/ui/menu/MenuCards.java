package com.club.ui.menu;

import com.club.ui.backend.Backends;
import com.club.compat.Mtx;
import com.club.ui.backend.UiTexture;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.util.Identifier;
import com.club.ui.*;
import com.club.ui.component.UiContextImpl;
import com.club.ui.menu.MenuContent.Module;
import java.util.List;
import static com.club.ui.menu.ClubMenuScreen.*;
import static com.club.ui.menu.MenuType.*;

/** Single-line catalogue with one hit region per action. Positions are in ClubCanvas units. */
final class MenuCards {
    static final List<String> ORDER = List.of(
            "Animations", "Hands", "Zoom", "Low Shield", "No Bobbing", "No Hurt Cam",
            "FPS", "Armor", "Status Effects", "Target Info", "Hit Distance", "HUD Editor",
            "Screen Stretch", "Fullbright", "Hit Outline", "Small Totem", "No Fire Overlay", "Particles",
            "Toggle Sprint", "Sprint Indicator", "Hitboxes", "Saturation", "Shulker Tooltip", "Wear Alert");
    private static final String[] TIPS = {
            "Меняет траекторию и скорость взмаха руки.",
            "Настраивает размер, положение и угол предметов в руках.",
            "Приближает изображение, пока вы удерживаете клавишу.",
            "Опускает щит при блокировании, чтобы он меньше закрывал обзор.",
            "Убирает раскачивание камеры при ходьбе.",
            "Убирает наклон камеры при получении урона.",
            "Показывает текущую частоту кадров.",
            "Показывает экипировку и запас прочности.",
            "Показывает уровень и оставшееся время каждого эффекта.",
            "Показывает здоровье цели под прицелом без учёта поглощения.",
            "Показывает расстояние до цели в момент попытки удара.",
            "Здесь можно изменить положение и размер виджетов.",
            "Меняет пропорции игрового изображения.",
            "Делает тёмные участки мира светлее.",
            "Выделяет игрока белым контуром после подтверждённого урона.",
            "Уменьшает анимацию тотема и поднимает её выше прицела.",
            "Убирает пламя перед камерой. Отдельного индикатора горения нет.",
            "Выберите, какие частицы будут видны в мире.",
            "Включает бег без удержания клавиши спринта.",
            "Показывает режим автоспринта и фактический бег.",
            "Настраивает вид контуров при включённых хитбоксах.",
            "Показывает, сколько голода и насыщения восстановит еда.",
            "Показывает предметы внутри шалкера при наведении.",
            "Предупреждает звуком, когда у предмета осталось 10 % прочности или меньше."
    };
    private static final Identifier SYMBOLS = Identifier.of("club", "ui/menu-symbols.png");
    private static final Identifier MOON = Identifier.of("club", "ui/crescent.png");
    private static final Identifier SKY = Identifier.of("club", "ui/constellation.png");
    private static final Identifier HEADER = Identifier.of("club", "ui/menu-header.png");
    private final UiContextImpl ui = new UiContextImpl();
    private float mx = -1;
    private Module hinted;

    void beginPaint(float x) { mx=x; hinted=null; }

    static boolean simple(String name) {
        return switch (name) {
            case "No Bobbing", "No Hurt Cam", "Low Shield", "No Fire Overlay", "Small Totem", "Hit Outline",
                 "Saturation", "Wear Alert", "Shulker Tooltip", "Fullbright", "Toggle Sprint",
                 "Hit Distance", "Sprint Indicator", "Target Info", "FPS" -> true;
            default -> false;
        };
    }

    static IconGlyph shortcut(String name) {
        return switch(name) {
            case "Fullbright", "Toggle Sprint" -> IconGlyph.CC_KEYBOARD;
            case "FPS", "Hit Distance", "Target Info", "Sprint Indicator" -> IconGlyph.CC_POSITION;
            case "Wear Alert" -> IconGlyph.CC_SOUND;
            default -> null;
        };
    }

    void glyph(IconGlyph glyph, float x, float y, float size, int tint) {
        if (IconGlyph.available()) glyph.draw(ui,x,y,size,Color.scaleAlpha(tint, Ui.renderer().currentOpacity()));
    }

    void symbol(Module m, float x, float cy, float size, int color, float on) {
        int i=ORDER.indexOf(m.name());
        if (i>=0) tile(Backends.current(),i,x+size/2,cy,size,color);
        else if (IconGlyph.available()) glyph(m.icon(),x,cy-size/2,size,color);
        else center(Words.text(MenuCatalog.label(m)).substring(0,1),x+size/2,cy,TITLE,10,color);
    }

    private static void tile(DrawContext ctx,int i,float cx,float cy,float size,int tint) {
        Mtx.push(ctx);
        try {
            Mtx.translate(ctx,cx,cy);
            Mtx.scale(ctx,size/24f);
            UiTexture.drawTinted(ctx,SYMBOLS,-12,-12,24,24,96*(i%8),96*(i/8),96,96,768,384,tint);
        } finally { Mtx.pop(ctx); }
    }

    // This clock belongs to the client. A popup, screen replacement or focus
    // change must not send the star or the petals back to the start.
    private static final long HEADER_ORIGIN = System.nanoTime();

    static double headerSeconds(long now) {
        return (now - HEADER_ORIGIN) * 1e-9;
    }

    void headerArt(DrawContext context,float x,float y,float space,boolean animate) {
        if(space<60)return;
        float width=Math.min(370,space*2.88f);
        float sky=skyWeight();
        Mtx.push(context);
        try {
            Mtx.translate(context,x+space*.5f-width*.456f,y);
            Mtx.scale(context,width/370f);
            if(sky<1)UiTexture.draw(context,HEADER,0,-19,370,38,0,0,1560,160,1560,160,1-sky);
            if(sky>0)UiTexture.draw(context,SKY,0,-19,370,38,0,0,1560,160,1560,160,sky);
            double seconds=animate ? headerSeconds(System.nanoTime()) : 0;
            if(sky>0){
                if(animate)trace(context,(float)(seconds%7.2),sky);
                UiTexture.draw(context,MOON,0,-19,370,38,0,0,1560,160,1560,160,sky);
            }
            if(!animate)return;
            if(sky<1){
                petal(context,seconds/6.4+.12,139,-7,.88f*(1-sky));
                petal(context,seconds/8.1+.63,177,-12,.74f*(1-sky));
                petal(context,seconds/7.2+.34,201,-4,.64f*(1-sky));
            }
        } finally { Mtx.pop(context); }
    }

    private static void petal(DrawContext ctx,double phase,float x,float y,float opacity) {
        double t=phase-Math.floor(phase);
        double sway=Math.sin(t*7+x);
        float cx=x+(float)(10*t+4*sway),cy=y+(15-y)*(float)t;
        float alpha=opacity*(float)Math.min(1,Math.min(t*6,(1-t)*4));
        MenuOrnaments.PETAL.drawLayer(ctx,cx,cy,(float)(t*3.1+sway),alpha,false);
    }

    private static void trace(DrawContext ctx,float t,float sky) {
        float alpha=sky*StarPath.fade(t);
        if(alpha<.005f)return;
        float p=StarPath.position(t),tail=StarPath.tail(t);
        int head=StarPath.section(p);
        Mtx.push(ctx);
        try {
            Mtx.translate(ctx,0,-19);
            Mtx.scale(ctx,370f/780f);
            var r=Ui.renderer();
            // Split each sliver at the star centres. A tail must never cut across a corner.
            for(int j=0;j<7 && tail>.05f;j++){
                float a=Math.max(0,p-tail*(j+1)/7),b=p-tail*j/7;
                if(b<=a)break;
                for(int i=StarPath.section(a);i<=head && StarPath.stop(i-1)<b;i++){
                    float end=Math.min(b,StarPath.stop(i));
                    if(end>a+.01f)r.line(StarPath.x(i,a),StarPath.y(i,a),StarPath.x(i,end),StarPath.y(i,end),
                            1.15f,Color.scaleAlpha(0xBCE7CFFF,alpha*(7-j)/7));
                    a=end;
                }
            }
            float near=Math.min(p-StarPath.stop(head-1),StarPath.stop(head)-p);
            float pulse=StarPath.smooth(1-near/13);
            tile(ctx,24,StarPath.x(head,p),StarPath.y(head,p),24*(.98f+.25f*pulse),
                    Color.scaleAlpha(0xFFFFFFFF,.79f*alpha));
        } finally { Mtx.pop(ctx); }
    }

    static String tip(Module m) {
        if("Appearance".equals(m.name()))return Words.ru()?"Лёгкий режим отключает эффекты и сохраняет ваш выбор.":"Lightweight mode pauses effects and keeps your preferences.";
        int i=ORDER.indexOf(m.name());
        return Words.ru() && i>=0 ? TIPS[i] : Words.text(m.desc());
    }
    Module hinted() { return hinted; }

    void add(MenuList list, Module module, Box row, boolean editing, Runnable open, Runnable quick) {
        String key=module.name(), id=nameId(key), toggle=toggleId(key), extra="quick/"+key;
        boolean switched=module.hasToggle(), direct=MenuCatalog.direct(module), simple=simple(key);
        IconGlyph tool=shortcut(key);
        float sw=switched?27:0, toolW=tool==null?0:tool==IconGlyph.CC_KEYBOARD?32:19;
        Box click=new Box(row.x(),row.y(),row.w()-sw-toolW,row.h());
        list.add(id,row,click,(b,hover,focus)->{
            boolean over=b.contains(mx, currentY);
            if(over||focus)hinted=module;
            var r=Ui.renderer();
            float hot=list.motion.hover(id,over||focus||editing);
            float on=list.motion.position("switch/"+toggle,switched&&!module.enabled()?0:1);
            float x=b.x(),y=b.y()+1,w=b.w(),h=b.h()-2;
            if(hot>.01f){
                r.gradient(x,y,w,h,4,Color.scaleAlpha(menuColor(0x1EFFAFCA,0x1ECBB6ED),hot),Color.scaleAlpha(0x0CFFF5FE,hot),Axis.HORIZONTAL);
                if(over) {
                    float cx=Math.clamp(mx,x+4,x+w-4), l=Math.max(x+3,cx-66),right=Math.min(x+w-3,cx+66);
                    int light=Color.scaleAlpha(0x07FFF4FA,hot);
                    r.gradient(l,y+1,cx-l,h-2,0,0x00FFF4FA,light,Axis.HORIZONTAL);
                    r.gradient(cx,y+1,right-cx,h-2,0,light,0x00FFF4FA,Axis.HORIZONTAL);
                }
            }
            if(focus)r.border(x,y,w,h,4,.75f,ClubMenuScreen.menuAccent());
            float size=10.4f+.45f*hot;
            int ink=direct?0xFFD4D5DF:Color.lerp(0xFFAFB1C4,0xFFCED0DE,on);
            symbol(module,x+11.5f-size/2,b.cy(),size,Color.lerp(ink,menuColor(0xFFFFC7D9,0xFFD8CCEF),hot),on);
            String label=Words.text(MenuCatalog.label(module));
            float edge=b.right()-sw-toolW-3;
            boolean zoom=key.equals("Zoom");
            String detail=zoom?java.util.Objects.requireNonNullElse(MenuCatalog.keyName(module),Words.ru()?"Назначить":"Set key"):"";
            float chip=zoom?Math.clamp(Ui.text().width(detail,BODY,7.6f)+7,16,65):0;
            float available=edge-x-24-(direct?17:zoom?chip+4:0);
            float titleSize=Ui.text().width(label,BODY,9.85f)>available?9.35f:9.85f;
            String actual=fit(label,BODY,titleSize,available);
            text(actual,x+21,b.cy(),BODY,titleSize,editing?menuColor(0xFFFFD1E0,0xFFDFD6EE):
                    Color.lerp(menuColor(0xFFBABDCE,0xFFBDBFD4),TEXT,Math.max(on,hot)));
            float after=x+24+Ui.text().width(actual,BODY,titleSize);
            if(!simple&&!direct&&hot>.01f&&after+13<edge-chip-5)
                glyph(IconGlyph.CC_ADJUST,after,b.cy()-4.5f,9,Color.scaleAlpha(ClubMenuScreen.menuAccent(),hot));
            if(direct)glyph(IconGlyph.CC_NEXT,b.right()-18,b.cy()-4.8f,9.6f,ClubMenuScreen.menuAccent());
            if(zoom){
                float x0=b.right()-5-chip;
                r.roundedRect(x0,b.cy()-5.4f,chip,10.8f,2.4f,0x10F2E7FF);
                r.border(x0,b.cy()-5.4f,chip,10.8f,2.4f,.55f,Color.lerp(0x27F2E7FF,0x51F2E7FF,hot));
                center(fit(detail,BODY,7.6f,chip-4),x0+chip/2,b.cy(),BODY,7.6f,0xFFD8D8E6);
            }
        },open,null,null);
        if(tool!=null)list.add(extra,new Box(row.right()-sw-toolW,row.y(),toolW,row.h()),(b,h,f)->{
            float hot=Math.max(list.motion.hover(extra,h||f),list.motion.hoverValue(id));
            if(f||h)hinted=module;
            String bound=tool==IconGlyph.CC_KEYBOARD?MenuCatalog.keyName(module):null;
            if(bound!=null&&hot>.01f) {
                String s=fit(bound,BODY,8,toolW-6);
                float kw=Math.min(toolW-1,Ui.text().width(s,BODY,8)+7);
                Ui.renderer().border(b.right()-kw,b.cy()-6,kw,12,2.5f,.5f,Color.scaleAlpha(h?ClubMenuScreen.menuAccent():LINE,hot));
                right(s,b.right()-3,b.cy(),BODY,8,Color.scaleAlpha(TEXT,hot));
            } else if(hot>.01f) glyph(tool,b.right()-13,b.cy()-5.5f,11,Color.scaleAlpha(h||f?ClubMenuScreen.menuAccent():MUTED,hot));
        },quick);
        if(switched)list.add(toggle,new Box(row.right()-sw,row.y(),sw,row.h()),(b,h,f)->{
            if(h||f)hinted=module;
            paintSwitch(list,toggle,b,module.enabled(),h||f);
        },()->module.setEnabled(!module.enabled()));
    }

    private float currentY;
    void pointer(float x,float y){beginPaint(x);currentY=y;}

    static void paintSwitch(MenuList list,String id,Box b,boolean on,boolean hover){
        float t=list.motion.position("switch/"+id,on?1:0);
        float hot=list.motion.hover(id,hover);
        var r=Ui.renderer();
        float x=b.right()-21.75f,y=b.cy()-4.25f;
        int track=Color.lerp(0x32ABB2CD,menuColor(0x50FFB3CF,0x50C5AFE5),t);
        r.roundedRect(x,y,17,8.5f,4.25f,Color.lerp(track,menuColor(0xA8FFC5D8,0xA8DBCCF6),hot*.23f));
        r.border(x,y,17,8.5f,4.25f,.45f,Color.lerp(0x16E9EBFF,menuColor(0x29FAB2CB,0x29D5C2EE),t));
        float stretch=4*t*(1-t),diameter=5.7f*(1+.075f*hot);
        float w=diameter*(1+.21f*stretch),h=diameter*(1-.09f*stretch);
        float left=x+4.25f+8.5f*t-w/2,top=b.cy()-h/2;
        r.roundedRect(left,top+.5f,w,h,h/2,0x300F1020);
        r.roundedRect(left,top,w,h,h/2,Color.lerp(0xFFA8AEC1,menuColor(0xFFFFBBD3,0xFFCAB9EE),t));
    }

    static void paintState(Box b, String value, float active, boolean hover) {
        var r = Ui.renderer();
        if (active > 0) r.roundedRect(b.cx() - 10, b.bottom() - 2, 20, 1.3f, .65f, Color.scaleAlpha(ClubMenuScreen.menuAccent(), active));
        center(value, b.cx(), b.cy(), BODY, 8.9f, hover ? TEXT : Color.lerp(MUTED, TEXT, active));
    }
}
