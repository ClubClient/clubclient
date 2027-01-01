package com.club.ui.menu;

import com.club.ui.Words;
import com.club.modules.itemview.FlatItems;
import com.club.modules.itemview.Strike;
import com.club.modules.itemview.ItemView;

import com.club.config.ClubConfig;
import com.club.combat.HitboxColors;
import com.club.modules.screenstretch.ScreenStretchModule;
import com.club.modules.binds.HoldKeys;
import com.club.modules.binds.KeyConflicts;
import com.club.modules.binds.ModuleBinds;
import com.club.modules.particles.ParticleCatalog;
import com.club.modules.particles.ParticleGroup;
import com.club.modules.particles.ParticleVisibility;
import com.club.modules.screenstretch.StretchPreset;
import com.club.ui.Ui;
import com.club.ui.component.DuoPaint;
import com.club.ui.Color;
import com.club.ui.menu.MenuContent.ActionSetting;
import com.club.ui.menu.MenuContent.CheckSetting;
import com.club.ui.menu.MenuContent.DropdownSetting;
import com.club.ui.menu.MenuContent.Module;
import com.club.ui.menu.MenuContent.PaletteSetting;
import com.club.ui.menu.MenuContent.Setting;
import com.club.ui.menu.MenuContent.SliderSetting;
import com.club.ui.menu.MenuContent.ToggleSetting;
import com.club.ui.theme.ClubSurfaces;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.util.InputUtil;

import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.BooleanSupplier;

import static com.club.ui.menu.ClubMenuScreen.*;
import static com.club.ui.menu.MenuType.*;
import static org.lwjgl.glfw.GLFW.*;

/** Settings rows built from live module controls and resource-backed particle entries. */
final class MenuDetails {
    private final MenuExamples example = new MenuExamples();
    private final Runnable openSprintIndicator;
    private Module module;
    private DropdownSetting choice;
    private boolean binding, reserved;
    private long confirmUntil;
    private String keyFeedback;
    private ParticleGroup particleGroup;
    private Runnable undoParticles;

    private void bulkParticles(java.util.List<net.minecraft.util.Identifier> ids, boolean visible) {
        var changed = ids.stream().filter(id -> ParticleVisibility.isHidden(id) == visible).toList();
        if (changed.isEmpty()) return;
        ParticleVisibility.setVisible(changed, visible);
        undoParticles = () -> ParticleVisibility.setVisible(changed, !visible);
    }

    MenuDetails(Runnable openSprintIndicator) { this.openSprintIndicator = openSprintIndicator; }

    void select(Module module) {
        this.module = module;
        undoSide = null;
        palette=-1;scene=null;typing=null;digits="";handDrag=false;
        if (module != null && module.name().equals("Animations")) {
            items.scene = 1;
            items.restart();
        } else {
            items.scene = 0;
            items.pause(0);
        }
        choice = null;
        confirmUntil = 0;
        keyFeedback = null;
        example.select(module);
        cancelBinding();
    }

    void resetParticleGroup() { pickingGroup=false; particleGroup = null; undoParticles = null; }
    void prepareMatch(String id) {
        if ("Hitboxes".equals(module.name()) && id.equals("setting/Default")) palette=1;
    }

    void buildHorizon(MenuList list) {
        Box a = list.bounds();
        var top = new Box(a.right() - 48, a.y() + 2, 48, ROW);
        list.add("details/enabled", top, (b, h, f) ->
                MenuCards.paintSwitch(list, "details/enabled", b, module.enabled(), h),
                () -> module.setEnabled(!module.enabled()));
        example.build(list, new Box(a.x(), a.y() + 32, a.w(), a.h() - 32), true);
    }
    void releaseTest() { example.release(); }
    void paintItemExample(DrawContext context, MenuList list, float scale) { example.paintItems(context, list, scale); }

    private int palette = -1;
    private Box scene;
    private boolean handDrag;
    private double grabX,grabY;
    private float oldX,oldY;
    private SliderSetting typing;
    private String digits = "";
    private static String tr(String ru,String en){return Words.ru()?ru:en;}

    int popoverHeight() {
        return switch(module.name()){
            case "Animations" -> 215+(choice!=null?84:0);
            case "Hands" -> 190;
            case "Armor" -> 114+(choice!=null?21:0);
            case "Status Effects" -> 92+(choice!=null?21:0);
            case "Zoom" -> 138;
            case "Hitboxes" -> palette<0?137:181;
            case "Screen Stretch" -> 112;
            case "FPS" -> 34+(int)ROW+23+22+22+6;
            case "Appearance" -> 29 + 2 + 4*(int)ROW + 21 + 3 + 5;
            default -> 121;
        };
    }

    void beginBinding(Module target){
        select(target);
        binding=true;
    }
    String captureHint(){
        if(!binding)return null;
        if(reserved)return Words.text("This key opens ClubClient.");
        if(pendingKey!=null)return keyFeedback;
        return Words.text(MenuCatalog.label(module))+" · "+tr("Нажмите клавишу. Delete снимает, Esc отменяет.","Press a key. Delete clears, Esc cancels.");
    }

    boolean numberKey(int key) {
        if(typing==null)return false;
        if(key==GLFW_KEY_ESCAPE){typing=null;return true;}
        if(key==GLFW_KEY_ENTER||key==GLFW_KEY_KP_ENTER||key==GLFW_KEY_TAB){
            commitNumber();return key!=GLFW_KEY_TAB;
        }
        if(key==GLFW_KEY_BACKSPACE&&!digits.isEmpty())digits=digits.substring(0,digits.length()-1);
        if(key==GLFW_KEY_DELETE)digits="";
        if(key==GLFW_KEY_UP||key==GLFW_KEY_DOWN){
            var field=typing;
            commitNumber();
            sliderValue(field,field.get().get()+(key==GLFW_KEY_UP?1:-1)*field.step());
            ClubConfig.save();
        }
        return true;
    }
    boolean numberInput(String text){
        if(typing==null)return false;
        if(digits.length()<7) {
            String next=digits+text.replace(',','.');
            if(next.matches("-?[0-9]*[.]?[0-9]*"))digits=next;
        }
        return true;
    }
    void commitNumber(){
        if(typing!=null&&!digits.isEmpty()){
            try{float v=Float.parseFloat(digits);sliderValue(typing,v);ClubConfig.save();}
            catch(NumberFormatException ignored){} // An unfinished sign or decimal leaves the value intact.
        }
        typing=null;digits="";
    }

    private static String number(float v,String suffix){
        String t=String.valueOf(Math.round(v*100)/100f);
        if(t.endsWith(".0"))t=t.substring(0,t.length()-2);
        return (Words.ru()?t.replace('.',','):t)+suffix;
    }

    private void numeric(Rows rows,Box box,String label,SliderSetting value,String suffix){
        String id="setting/"+value.label();
        rows.list.add(id,box,(b,h,f)->{
            boolean edit=typing!=null&&value.label().equals(typing.label());
            float width=Math.clamp(b.w()-Ui.text().width(label,BODY,9.3f)-9,33,Math.min(49,Math.max(33,b.w()-16)));
            text(fit(label,BODY,9.3f,b.w()-width-6),b.x()+3,b.cy(),BODY,9.3f,TEXT);
            var r=Ui.renderer();
            r.roundedRect(b.right()-width,b.y()+2,width,b.h()-4,3,edit||h?ClubMenuScreen.menuHover():0x380C0E19);
            String current=edit?digits+"|":number(value.get().get(),suffix);
            right(fit(current,BODY,9,width-6),b.right()-3,b.cy(),BODY,9,ClubMenuScreen.menuAccent());
        },()->{typing=value;digits="";},null,dir->{sliderValue(value,value.get().get()+dir*value.step());ClubConfig.save();});
    }

    private void compactItems(Rows rows,boolean motion){
        var config=ClubConfig.get();
        var view=config.itemView;
        var swing=config.strikes;
        var side=view.side(items.right);
        var other=view.side(!items.right);
        if(motion){
            var options=new DropdownSetting("Swing",java.util.Arrays.stream(paths).map(p->Words.ru()?p.ru:p.en).toArray(String[]::new),
                    ()->Strike.named(swing.style).ordinal(),i->{swing.style=paths[i].name();items.restart();ClubConfig.save();});
            compactChoice(rows,"motion/style",tr("Взмах","Swing"),options);
            range(rows,"Tempo",tr("Темп","Tempo"),"×",.55f,1.75f,.05f,1,()->swing.tempo,v->swing.tempo=v);
            range(rows,"Travel",tr("Размах","Travel"),"%",.45f,1.25f,.05f,1,()->swing.amplitude,v->swing.amplitude=v);
            range(rows,"Frame",tr("Кадр","Frame"),"%",0,1,.01f,0,items::phase,items::pause);
            var actions=rows.next(24);
            rows.add("preview/play",part(actions,0,3),(b,h,f)->{
                Ui.renderer().roundedRect(b.x()+2,b.y()+2,b.w()-4,b.h()-4,4,h?ClubMenuScreen.menuSelection():ClubMenuScreen.menuHover());
                center(items.play?tr("Пауза","Pause"):tr("Повтор","Replay"),b.cx(),b.cy(),BODY,9,ClubMenuScreen.menuAccent());
            },()->{if(items.play)items.pause(items.phase());else items.resume();});
            rows.button("preview/flip",part(actions,1,3),items.right?tr("Справа","Right"):tr("Слева","Left"),()->items.right=!items.right);
            rows.button("details/reset",part(actions,2,3),tr("Сброс","Reset"),()->{
                swing.tempo=swing.amplitude=1;swing.style="ARC";items.pause(0);ClubConfig.save();
            });
        }else{
            rows.value("side/change",tr("Рука","Hand"),items.right?tr("Справа","Right"):tr("Слева","Left"),true,()->items.right=!items.right);
            range(rows,"Scale",tr("Размер","Scale"),"×",.45f,1.70f,.01f,1,()->side.scale,v->side.scale=v);
            Box xy=rows.next(23);
            numeric(rows,part(xy,0,3),"X",new SliderSetting("Spread",-.2f,.12f,.01f,()->side.x,v->side.x=v),"");
            numeric(rows,part(xy,1,3),"Y",new SliderSetting("Lift",-.12f,.32f,.01f,()->side.y,v->side.y=v),"");
            numeric(rows,part(xy,2,3),tr("Угол","Tilt"),new SliderSetting("Tilt",-65,65,1,()->side.tilt,v->side.tilt=v),"°");
            var tools=rows.next(24);
            rows.button("side/copy",new Box(tools.x(),tools.y(),tools.w()*.5f,24),items.right?tr("Копировать влево","Copy to left"):tr("Копировать вправо","Copy to right"),()->copySide(side,other));
            rows.button("side/reset",part(tools,2,4),tr("Сброс","Reset"),()->copySide(new ItemView.Side(),side));
            if(undoSide!=null)rows.button("side/undo",part(tools,3,4),tr("Отмена","Undo"),()->{undoSide.run();undoSide=null;ClubConfig.save();});
        }
        Box panel=rows.next(56);
        rows.add("preview/scene",panel,(b,h,f)->{
            scene=b;
            var r=Ui.renderer();
            r.roundedRect(b.x()+2,b.y()+2,b.w()-4,b.h()-4,5,0x770D0D1D);
            r.rect(b.cx()-3,b.cy(),6,.55f,0x99FFFFFF);
            r.rect(b.cx(),b.cy()-3,.55f,6,0x99FFFFFF);
            text(motion?tr("Взмах","Swing"):tr("Тяните мышью","Drag to position"),b.x()+7,b.y()+10,BODY,7.4f,MUTED);
        },()->{});
    }

    private final net.minecraft.item.ItemStack sampleSword = new net.minecraft.item.ItemStack(net.minecraft.item.Items.DIAMOND_SWORD);
    private final net.minecraft.item.ItemStack sampleShield = new net.minecraft.item.ItemStack(net.minecraft.item.Items.SHIELD);
    void renderHands(DrawContext ctx,MenuList list){
        if(scene==null||module==null||!("Hands".equals(module.name())||"Animations".equals(module.name())))return;
        if(list.visibleBox("preview/scene")==null)return;
        var cfg=ClubConfig.get();
        float fraction=items.phase();
        var area=list.bounds();
        if(scene.y()+2>=area.bottom()||scene.bottom()-2<=area.y())return;
        var renderer=Ui.renderer();
        renderer.pushClip(area.x(),Math.max(area.y(),scene.y()+1),area.w(),Math.min(area.bottom(),scene.bottom()-1)-Math.max(area.y(),scene.y()+1));
        try {
            for(int i=0;i<2;i++){
                boolean right=i==1;
                boolean moving="Animations".equals(module.name())&&right==items.right;
                var pose=moving?Strike.named(cfg.strikes.style).sample(fraction,cfg.strikes.amplitude):Strike.Pose.REST;
                var pos=ItemView.place(cfg.itemView.side(right),right,right,!right,154,106,1,pose);
                com.club.compat.Mtx.push(ctx);
                try {
                    float size=pos.side()*(right?1.38f:1.04f);
                    float px=scene.cx()-77+pos.x(),py=scene.cy()+(pos.y()-84)*.54f+(right?4:0);
                    com.club.compat.Mtx.translate(ctx,px,py);
                    com.club.compat.Mtx.rotateZ(ctx,pos.radians());
                    com.club.compat.Mtx.scale(ctx,size/16f);
                    com.club.compat.Mtx.translate(ctx,-pos.gripX(),-pos.gripY());
                    ctx.drawItem(right?sampleSword:sampleShield,0,0);
                } finally {com.club.compat.Mtx.pop(ctx);}
            }
        }finally{renderer.popClip();}
    }
    void grab(Box scene,double x,double y){
        if(scene==null||module==null||!module.name().equals("Hands")||ClubConfig.readOnlyReason()!=null)return;
        items.right=x>=scene.cx();grabX=x;grabY=y;handDrag=true;
        var side=ClubConfig.get().itemView.side(items.right);oldX=side.x;oldY=side.y;
    }
    boolean moveHand(double x,double y){
        if(!handDrag)return false;
        var side=ClubConfig.get().itemView.side(items.right);
        side.x=Math.clamp(Math.round((oldX+(items.right?1:-1)*(x-grabX)/154)*100)/100f,-.2f,.12f);
        side.y=Math.clamp(Math.round((oldY-(y-grabY)/57.24)*100)/100f,-.12f,.32f);
        return true;
    }
    void releaseHand(){if(handDrag){handDrag=false;ClubConfig.save();}}

    private void compactChoice(Rows rows,String id,String name,DropdownSetting setting){
        boolean opened=choice!=null&&choice.label().equals(setting.label());
        rows.value(id,name,setting.options()[setting.get().getAsInt()],true,()->choice=opened?null:setting);
        if(!opened)return;
        int n=setting.options().length;
        for(int i=0;i<n;i+=2){
            Box line=rows.next(21);
            for(int j=0;j<2&&i+j<n;j++){
                int k=i+j;
                String target=id.equals("motion/style")?"move/"+paths[k].name():id+"/"+k;
                itemChoice(rows,target,part(line,j,2),setting.options()[k],setting.get().getAsInt()==k,
                        ()->{setting.set().accept(k);choice=null;});
            }
        }
    }

    private void colors(Rows rows){
        var settings=module.settings();
        Box top=rows.next(24);
        for(int i=0;i<2;i++){
            int index=i;
            var color=(PaletteSetting)settings.get(i);
            rows.add("setting/"+color.label(),part(top,i,2),(b,h,f)->{
                text(fit(color.label(),BODY,9,b.w()-23),b.x()+4,b.cy(),BODY,9,h?ClubMenuScreen.menuAccent():TEXT);
                Ui.renderer().roundedRect(b.right()-17,b.cy()-5,10,10,3,color.swatchesArgb()[color.get().getAsInt()]|0xFF000000);
            },()->palette=palette==index?-1:index);
        }
        if(palette>=0){
            var color=(PaletteSetting)settings.get(palette);
            for(int i=0;i<color.swatchesArgb().length;i+=8){
                Box line=rows.next(22);
                for(int j=0;j<8&&i+j<color.swatchesArgb().length;j++){
                    int k=i+j;
                    rows.add("setting/"+color.label()+"/"+k,part(line,j,8),(b,h,f)->{
                        var r=Ui.renderer();
                        r.roundedRect(b.x()+2,b.cy()-7,b.w()-4,14,3,color.swatchesArgb()[k]|0xFF000000);
                        if(k==color.get().getAsInt()||h)r.border(b.x()+.5f,b.cy()-8.5f,b.w()-1,17,4,.8f,TEXT);
                    },()->{color.set().accept(k);palette=-1;ClubConfig.save();});
                }
            }
        }
        numeric(rows,rows.next(23),tr("Толщина","Width"),(SliderSetting)settings.get(2),"×");
        addSetting(rows,settings.get(3));
    }

    void buildCompact(MenuList list,Runnable close,Module background) {
        Rows rows=new Rows(list);
        scene=null;
        switch(module.name()){
            case "Hands","Animations" -> compactItems(rows,module.name().equals("Animations"));
            case "Armor","Status Effects" -> {
                for(var setting:module.settings()){
                    if(setting instanceof DropdownSetting d)compactChoice(rows,"setting/"+d.label(),d.label(),d);
                    else if(setting instanceof ActionSetting a)rows.position("setting/"+a.label(),a);
                }
            }
            case "Screen Stretch" -> {
                var d=(DropdownSetting)module.settings().getFirst();
                for(int i=0;i<d.options().length;i+=2){
                    Box line=rows.next(23);
                    for(int j=0;j<2&&i+j<d.options().length;j++){
                        int k=i+j;
                        itemChoice(rows,"setting/Preset/"+k,part(line,j,2),d.options()[k],d.get().getAsInt()==k,
                                ()->{d.set().accept(k);close.run();});
                    }
                }
            }
            case "Zoom" -> {
                addBinding(rows);
                numeric(rows,rows.next(22),tr("Приближение","Strength"),(SliderSetting)module.settings().getFirst(),"×");
                var smooth=(SliderSetting)module.settings().get(1);
                range(rows,"Smoothness",tr("Плавность","Smooth"),"%",0,1,.05f,.5f,smooth.get(),smooth.set());
                rows.button("details/reset",rows.next(22),tr("Сброс","Reset"),module.reset());
            }
            case "Hitboxes" -> {
                colors(rows);
                rows.button("details/reset",rows.next(22),tr("Сброс","Reset"),()->{palette=-1;module.reset().run();});
            }
            case "Appearance" -> {
                ClubConfig c=ClubConfig.get();
                rows.toggle("view/lite",tr("Лёгкий режим","Lightweight mode"),()->c.menuLite,()->{
                    if(ClubConfig.readOnlyReason()==null){c.menuLite=!c.menuLite;ClubConfig.save();}
                });
                rows.effect("view/decor",tr("Декор","Decorations"),c::showMenuDecorations,()->c.menuDecorations=!c.menuDecorations);
                rows.effect("view/motion",tr("Анимации меню","Menu animations"),c::animateMenu,()->c.menuAnimations=!c.menuAnimations);
                rows.effect("view/blur",tr("Размытие фона","Background blur"),c::blurMenu,()->c.menuBlur=!c.menuBlur);
                rows.label(c.menuLite?tr("Ваш выбор сохранён","Previous choices preserved")
                        :tr("Быстрый доступ · ПКМ по лого","Shortcut · Right-click the logo"),MUTED);
            }
            case "FPS" -> {
                rows.button("fps/position",rows.next(22),tr("Положение и размер","Position & size"),
                        ((ActionSetting)module.settings().getLast()).action());
                rows.toggle("fps/limit",tr("Ограничивать в фоне","Limit in background"),background::enabled,
                        () -> { background.setEnabled(!background.enabled()); ClubConfig.save(); });
                numeric(rows,rows.next(23),tr("Лимит в фоне","Background limit"),
                        (SliderSetting)background.settings().getFirst()," FPS");
                rows.button("fps/reset",rows.next(22),tr("Вернуть 15 FPS","Restore 15 FPS"),
                        () -> { background.reset().run(); ClubConfig.save(); });
            }
            case "Background FPS" -> {
                rows.toggle("details/enabled","Enabled",module::enabled,()->module.setEnabled(!module.enabled()));
                numeric(rows,rows.next(23),tr("В фоне","Limit"),(SliderSetting)module.settings().getFirst()," FPS");
                rows.button("details/reset",rows.next(22),tr("Вернуть 15 FPS","Restore 15 FPS"),module.reset());
            }
            default -> throw new IllegalStateException(module.name());
        }
    }
    private List<net.minecraft.util.Identifier> filtered=List.of();
    float particleEnd(MenuList list){
        int n=pickingGroup?1+ParticleGroup.values().length:filtered.size();
        return list.bounds().y()+n*ROW;
    }
    private Runnable groupChanged;
    private boolean pickingGroup;
    private static final List<String> BAR=List.of("particles/group","particles/hide","particles/show","particles/undo");
    List<String> barTargets(){return BAR;}
    private String groupTitle(){return particleGroup==null?tr("Все","All"):Words.text(particleGroup.label());}

    void buildCompactParticles(MenuList list,String query,Runnable resetScroll){
        groupChanged=resetScroll;
        var rows=new Rows(list);
        rows.y=list.bounds().y();
        var registry=ParticleCatalog.all();
        String term=query.strip().toLowerCase(Locale.ROOT);
        var found=registry.stream().filter(p -> term.isEmpty() || (p.label()+" "+p.id()+" "+Words.text(p.group().label()))
                .toLowerCase(Locale.ROOT).contains(term)).toList();
        var subset=found.stream().filter(p->particleGroup==null||p.group()==particleGroup).toList();
        filtered=subset.stream().map(ParticleCatalog.Entry::id).toList();
        if(pickingGroup){
            rows.group("particles/all","All effects",found.size(),particleGroup==null,()->{
                particleGroup=null;pickingGroup=false;resetScroll.run();});
            for(var g:ParticleGroup.values()){
                long count=found.stream().filter(p->p.group()==g).count();
                rows.group("particles/group/"+g.name(),g.label(),count,g==particleGroup,()->{
                    particleGroup=g;pickingGroup=false;resetScroll.run();});
            }
            return;
        }
        if(subset.isEmpty())rows.label("No matching particles",MUTED);
        for(var p:subset){
            String name=p.id().getNamespace().equals("minecraft")?p.label():p.id().toString();
            rows.toggle("particle/"+p.id(),name,()->!ParticleVisibility.isHidden(p.id()),
                    ()->ParticleVisibility.setVisible(p.id(),ParticleVisibility.isHidden(p.id())));
        }
    }

    Box barBox(Box box,String id){
        if(!BAR.contains(id))return null;
        float start=box.x()+8, w=box.w()-16, y=box.bottom()-28;
        return switch(id){
            case "particles/group" -> new Box(start,y,w*.41f,23);
            case "particles/hide" -> new Box(start+w*.41f,y,w*.23f,23);
            case "particles/show" -> new Box(start+w*.64f,y,w*.25f,23);
            default -> new Box(start+w*.89f,y,w*.11f,23);
        };
    }

    boolean barAction(String id){
        if(id==null||!BAR.contains(id))return false;
        if(id.equals("particles/group")){pickingGroup=!pickingGroup;groupChanged.run();return true;}
        if(ClubConfig.readOnlyReason()!=null||pickingGroup)return true;
        if(id.equals("particles/undo")){
            if(undoParticles!=null){undoParticles.run();undoParticles=null;}
        }else if(!filtered.isEmpty())bulkParticles(filtered,id.equals("particles/show"));
        return true;
    }

    boolean particleBar(Box box,float x,float y,String focus,boolean click){
        var r=Ui.renderer();
        if(!click)r.rect(box.x()+9,box.bottom()-30,box.w()-18,.5f,RULE);
        for(String id:BAR){
            Box b=barBox(box,id);
            boolean hot=b.contains(x,y)||id.equals(focus);
            if(click){if(hot)return barAction(id);continue;}
            if(hot)r.roundedRect(b.x(),b.y(),b.w(),b.h(),4,ClubMenuScreen.menuHover());
            boolean undo=id.endsWith("undo");
            if(undo){
                int c=undoParticles==null?0x66EEEFFC:ClubMenuScreen.menuAccent();
                if(com.club.ui.IconGlyph.available())com.club.ui.IconGlyph.CC_UNWIND.draw(particleUi,b.cx()-5.5f,b.cy()-5.5f,11,Color.scaleAlpha(c,r.currentOpacity()));
                else center("<",b.cx(),b.cy(),TITLE,10,c);
            }else{
                String label=id.endsWith("group")?groupTitle()+" · "+filtered.size():
                    id.endsWith("hide")?tr("Скрыть","Hide"):tr("Показать","Show");
                boolean group=id.endsWith("group");
                boolean possible=group||!pickingGroup&&filtered.stream().anyMatch(k->ParticleVisibility.isHidden(k)==id.endsWith("show"));
                center(fit(label,BODY,8.7f,b.w()-(group?15:4)),b.cx()-(group?4:0),b.cy(),BODY,8.7f,possible?(hot?TEXT:ClubMenuScreen.menuAccent()):0x88C5BFCF);
                if(group){
                    r.line(b.right()-10,b.cy()-1,b.right()-7,b.cy()+1.5f,.8f,ClubMenuScreen.menuAccent());
                    r.line(b.right()-7,b.cy()+1.5f,b.right()-4,b.cy()-1,.8f,ClubMenuScreen.menuAccent());
                }
            }
        }
        return false;
    }
    private final com.club.ui.component.UiContextImpl particleUi=new com.club.ui.component.UiContextImpl();

    boolean capturing() { return binding; }
    private String pendingKey;
    void cancelBinding() {
        if (pendingKey != null) keyFeedback = null;
        pendingKey = null;
        binding = false;
        reserved = false;
    }

    String dismissChoice() {
        if(pickingGroup){pickingGroup=false;groupChanged.run();return "particles/group";}
        if(palette>=0){palette=-1;return "setting/On player";}
        if (choice == null) return null;
        String id = choice.label().equals("Swing") ? "motion/style" : "setting/" + choice.label();
        choice = null;
        return id;
    }

    boolean tick() {
        if (confirmUntil == 0 || System.nanoTime() < confirmUntil) return false;
        confirmUntil = 0;
        return true;
    }

    void capture(int key, boolean menuKey, InputUtil.Key input) {
        if (key == GLFW_KEY_UNKNOWN) return;
        if (menuKey) {
            pendingKey = null;
            reserved = true;
            return;
        }
        if (key != GLFW_KEY_ESCAPE) {
            boolean clear = key == GLFW_KEY_DELETE || key == GLFW_KEY_BACKSPACE;
            String conflict = clear ? null : relocation(input.getTranslationKey(), true);
            if (!clear && conflict == null) {
                String other = KeyConflicts.other(input.getTranslationKey());
                if (other != null) conflict = Words.ru()
                        ? "Уже назначено на «" + other + "». Нажмите ещё раз для совместного использования."
                        : "Also used by " + other + ". Repeat to share.";
            }
            if (conflict != null && !input.getTranslationKey().equals(pendingKey)) {
                pendingKey = input.getTranslationKey();
                reserved = false;
                keyFeedback = conflict;
                return;
            }
            pendingKey = null;
            keyFeedback = clear ? "Key cleared." : relocation(input.getTranslationKey(), false);
            if (HoldKeys.isHold(module.name())) HoldKeys.set(module.name(), clear ? null : input);
            else ModuleBinds.set(module.name(), clear ? null : input.getTranslationKey());
        }
        cancelBinding();
    }

    private String relocation(String key, boolean pending) {
        for (String source : List.of("Zoom", "Fullbright", "Toggle Sprint")) {
            if (source.equals(module.name())) continue;
            String bound = HoldKeys.isHold(source) ? HoldKeys.boundKey(source) : ModuleBinds.boundKey(source);
            if (key.equals(bound)) {
                if (Words.ru()) return (pending ? "Нажмите ещё раз, чтобы забрать клавишу у «" : "Клавиша перенесена из «")
                        + Words.text(source) + "».";
                return (pending ? "Repeat to take from " : "Key moved from ") + source + ".";
            }
        }
        return null;
    }

    final FlatItems.Preview items = new FlatItems.Preview();
    private Runnable undoSide;
    private static final Strike[] paths = Strike.values();

    private void itemChoice(Rows rows, String id, Box box, String label, boolean on, Runnable action) {
        rows.add(id, box, (b,h,f) -> {
            actionSurface(b, rows.list.motion.hover(id,h || f), on, false);
            center(fit(label, BODY, 9.7f, b.w()-9), b.cx(), b.cy(), BODY, 9.7f,
                    on ? ClubMenuScreen.menuAccent() : (h || f ? TEXT : MUTED));
        }, action);
    }

    private static Box part(Box row, int i, int n) {
        float w=row.w()/n;
        return new Box(row.x()+i*w,row.y(),w,row.h());
    }

    private static String display(float v,String unit) {
        if(unit.equals("%"))return Math.round(v*100)+"%";
        if(unit.equals("°"))return (v>0?"+":"")+Math.round(v)+unit;
        String s=String.format(Locale.ROOT,"%.2f",v);
        return (v>0 && unit.isEmpty()?"+":"")+(Words.ru()?s.replace('.',','):s)+unit;
    }

    private void range(Rows rows,String key,String label,String unit,float min,float max,float step,
                       float reset,MenuContent.FloatGet get,com.club.ui.component.widget.FloatConsumer set) {
        Box row=rows.next(23);
        var slider=new SliderSetting(key,min,max,step,get,set);
        float caption=Math.min(row.w()*.43f,Math.max(46,Ui.text().width(label,BODY,9.8f)+11));
        float track=row.w()-caption-48;
        rows.add(null,new Box(row.x(),row.y(),caption,23),(b,h,f)->
                text(fit(label,BODY,9.8f,b.w()-5),b.x()+5,b.cy(),BODY,9.8f,TEXT),null);
        rows.list.add("setting/"+key,new Box(row.x()+caption,row.y()+1,track,21),(b,h,f)-> {
            float t=(get.get()-min)/(max-min);
            ClubSurfaces.menuSlider(Ui.renderer(),b.x()+6,b.cy(),b.w()-12,t,2.7f,7,ClubMenuScreen.menuAccent(),true);
        },null,x->sliderValue(slider,min+(max-min)*Math.clamp((x-6)/(track-12),0f,1f)),
                n->{sliderValue(slider,get.get()+step*n);ClubConfig.save();});
        rows.add("zero/"+key,new Box(row.right()-46,row.y()+1,46,21),(b,h,f)->{
            if(h||f)Ui.renderer().roundedRect(b.x(),b.y(),b.w(),b.h(),4,FIELD);
            right(display(get.get(),unit),b.right()-4,b.cy(),BODY,10.1f,ClubMenuScreen.menuAccent());
        },()->{set.accept(reset);ClubConfig.save();});
    }


    private void copySide(ItemView.Side from, ItemView.Side to) {
        var before=new ItemView.Side();
        before.copy(to);to.copy(from);
        undoSide=()->to.copy(before);
        ClubConfig.save();
    }



    private void addSetting(Rows rows, Setting setting) {
        String id = "setting/" + setting.label();
        switch (setting) {
            case ToggleSetting t -> {
                rows.toggle(id, t.label(), t.get(), () -> t.set().accept(!t.get().getAsBoolean()));
            }
            case CheckSetting c -> rows.toggle(id, c.label(), c.get(), () -> c.set().accept(!c.get().getAsBoolean()));
            case ActionSetting a -> {
                if (a.label().equals("Position & size")) {
                    rows.y += 5;
                    rows.position(id, a);
                } else rows.button(id, rows.next(ROW), a.label(), a.action());
            }
            case SliderSetting s -> addSlider(rows, id, s);
            case DropdownSetting d -> addChoice(rows, id, d);
            case PaletteSetting p -> addPalette(rows, id, p);
        }
    }

    private void addSlider(Rows rows, String id, SliderSetting slider) {
        var b = rows.next(39);
        float trackW = b.w() - 14;
        rows.add(null, new Box(b.x(), b.y(), b.w() - 53, 17), (rect, hover, focus) ->
            text(fit(slider.label(), BODY, 10.5f, rect.w() - 8), rect.x() + 7, rect.y() + 9, BODY, 10.5f, MUTED), null);
        rows.add(null, new Box(b.right() - 53, b.y(), 53, 17), (rect, hover, focus) -> {
            float value = slider.get().get();
            right(sliderText(slider, value), rect.right() - 7, rect.cy(), BODY, 10.1f, ClubMenuScreen.menuAccent());
        }, null);
        rows.list.add(id, new Box(b.x(), b.y() + 17, b.w(), 14), (rect, hover, focus) -> {
            float fraction = Math.clamp((slider.get().get() - slider.min()) / (slider.max() - slider.min()), 0, 1);
            ClubSurfaces.menuSlider(Ui.renderer(), rect.x() + 7, rect.cy(), trackW, fraction, 2.8f, 7, ClubMenuScreen.menuAccent(), true);
        }, null, x -> adjust(slider, slider.min() + Math.clamp((x - 7) / trackW, 0, 1) * (slider.max() - slider.min())),
                n -> { adjust(slider, slider.get().get() + slider.step() * n); ClubConfig.save(); });
        rows.add(null, new Box(b.x(), b.y() + 28, b.w(), 11), (rect, h, f) -> {
            text(sliderText(slider, slider.min()), rect.x() + 7, rect.cy(), BODY, 8.2f, MUTED);
            right(sliderText(slider, slider.max()), rect.right() - 7, rect.cy(), BODY, 8.2f, MUTED);
            float neutral = switch (slider.label()) {
                case "Strength" -> 4;
                case "Smoothness" -> .5f;
                default -> slider.min();
            };
            if (neutral > slider.min() && neutral < slider.max())
                center(sliderText(slider, neutral), rect.x() + 7 + trackW * (neutral - slider.min()) / (slider.max() - slider.min()),
                        rect.cy(), BODY, 8.2f, MUTED);
        }, null);
    }

    private static String sliderText(SliderSetting slider, float value) {
        String display = String.format(Locale.ROOT, "%.2f", value).replaceFirst("\\.?0+$", "");
        return (Words.ru() ? display.replace('.', ',') : display) + switch (slider.label()) {
            case "Strength", "Player line width" -> "×";
            case "Cap" -> " FPS";
            default -> "";
        };
    }

    private void adjust(SliderSetting s, float value) {
        if ("Player line width".equals(s.label())) example.previewPlayer(true);
        sliderValue(s, value);
    }

    static void sliderValue(SliderSetting slider, float raw) {
        float value = slider.min() + Math.round((raw - slider.min()) / slider.step()) * slider.step();
        // Keep a hundredth step from accumulating floating-point noise around the neutral point.
        if (slider.step() == .01f) value = Math.round(value * 100) / 100f;
        slider.set().accept(Math.clamp(value, slider.min(), slider.max()));
    }

    private void duo(Rows rows, String id, DropdownSetting d, int selected) {
        boolean layout = d.label().equals("Layout");
        int active = layout ? 1 - selected : selected;
        float width = Math.min(67, (rows.width - 56) / 2);
        var row = rows.next(29);
        float start = row.right() - 5 - 2*width;
        rows.add(null, row, (b,h,f) -> {
            text(d.label(), b.x()+6, b.cy(), BODY, 10.1f, TEXT);
            DuoPaint.track(start, b.cy()-12, 2*width, 24, rows.list.motion.position("duo/" + id, active));
        }, null);
        for (int i = 0; i < 2; i++) {
            int option = layout ? 1-i : i;
            String key = id + "/" + option;
            String label = d.options()[option];
            rows.add(key, new Box(start + width*i, row.y()+2.5f, width, 24), (b,h,f) -> {
                float hot = rows.list.motion.hover(key, h || f);
                int ink = option == selected ? TEXT : Color.lerp(MUTED, TEXT, hot);
                DuoPaint.option(label, b.cx(), b.cy(), width, ink);
                if (f) Ui.renderer().border(b.x()+2, b.y()+2, b.w()-4, 20, 4, .75f, ClubMenuScreen.menuAccent());
            }, () -> d.set().accept(option));
        }
    }

    private void addChoice(Rows rows, String id, DropdownSetting dropdown) {
        int count = dropdown.options().length;
        if (count == 0) return;
        int selected = Math.clamp(dropdown.get().getAsInt(), 0, count - 1);
        boolean ratios = "Screen Stretch".equals(module.name());
        if (count == 2 && ("Status Effects".equals(module.name()) || "Armor".equals(module.name()))) {
            duo(rows, id, dropdown, selected);
            return;
        }
        if (ratios) {
            rows.label(dropdown.label(), MUTED);
            int columns = Math.min(3, count);
            float w = rows.width / columns;
            float height = 37;
            for (int i = 0; i < count; i++) {
                int option = (i + count - 1) % count;
                Box b = new Box(rows.x + i % columns * w, rows.y + i / columns * height, w - 3, height - 2);
                rows.add(id + "/" + option, b, (rect, hover, focus) -> {
                    var renderer = Ui.renderer();
                    float active = rows.list.motion.position(id + "/" + option, option == selected ? 1 : 0);
                    float hot = rows.list.motion.hover(id + "/" + option, hover || focus);
                    int ink = Color.lerp(MUTED, TEXT, hot);
                    float cx = rect.cx();
                    {
                        float aspect = StretchPreset.values()[option].aspect();
                        if (aspect <= 0) {
                            var window = net.minecraft.client.MinecraftClient.getInstance().getWindow();
                            aspect = window.getFramebufferWidth() / (float) Math.max(1, window.getFramebufferHeight());
                        }
                        float h = Math.min(12, (rect.w() - 15) / Math.max(1f, aspect)), wt = h * aspect;
                        float x = cx - wt / 2, y = rect.y() + 10 - h / 2 - hot;
                        if (active > 0) renderer.roundedRect(x, y, wt, h, 2, Color.scaleAlpha(ClubMenuScreen.menuSelection(), active));
                        renderer.border(x, y, wt, h, 2, .75f + .3f * active, Color.lerp(ink, ClubMenuScreen.menuAccent(), active));
                    }
                    if (active > 0) {
                        float line = Math.min(rect.w() - 10, 15) * active;
                        renderer.roundedRect(cx - line / 2, rect.bottom() - 2, line, 1.4f, .7f, Color.scaleAlpha(ClubMenuScreen.menuAccent(), active));
                    }
                    center(dropdown.options()[option], cx, rect.y() + 24,
                            option == selected ? TITLE : BODY, 9.3f, Color.lerp(ink, ClubMenuScreen.menuAccent(), active));
                }, () -> dropdown.set().accept(option));
            }
            rows.y += (count + columns - 1) / columns * height + 3;
            return;
        }
        rows.value(id, dropdown.label(), dropdown.options()[selected], true,
                () -> choice = choice == dropdown ? null : dropdown);
        if (choice != dropdown) return;
        for (int i = 0; i < count; i++) {
            int option = i;
            rows.value(id + "/" + i, "    " + dropdown.options()[i], option == selected ? "Selected" : "", false, () -> {
                dropdown.set().accept(option);
                choice = null;
            });
        }
    }

    private void selectPalette(int side) {
        example.previewPlayer(side == 0);
    }

    private void sharedPalette(Rows rows, List<Setting> settings) {
        int paletteSide = example.previewingPlayer() ? 0 : 1;
        var tabs = rows.next(26);
        for (int i = 0; i < 2; i++) {
            int side = i;
            var p = (PaletteSetting) settings.get(i);
            rows.add("setting/" + p.label(), new Box(tabs.x() + i * tabs.w() / 2, tabs.y(), tabs.w() / 2 - 2, 22),
                    (b,h,f) -> {
                        boolean active = paletteSide == side;
                        var r = Ui.renderer();
                        if (side == 0) {
                            float pos = rows.list.motion.position("colorSide", paletteSide);
                            r.roundedRect(b.cx() + pos * tabs.w() / 2 - 14, b.bottom() - 2, 28, 1.4f, .7f, ClubMenuScreen.menuAccent());
                        }
                        float width = Ui.text().width(p.label(), BODY, 9.5f);
                        r.circle(b.cx() - width / 2 - 3, b.cy() - .5f, 3.5f, HitboxColors.argb(p.get().getAsInt()));
                        center(p.label(), b.cx() + 6, b.cy() - .5f, BODY, 9.5f, active || h ? TEXT : MUTED);
                    }, () -> selectPalette(side));
        }
        var p = (PaletteSetting) settings.get(paletteSide);
        addPalette(rows, "palette", p);
        rows.add(null, rows.next(18), (b,h,f) -> {
            int index = Math.clamp(p.get().getAsInt(), 0, HitboxColors.NAMES.length - 1);
            text(HitboxColors.NAMES[index], b.x() + 5, b.cy(), BODY, 9, MUTED);
            right(String.format(Locale.ROOT, "#%06X", HitboxColors.argb(index) & 0xFFFFFF), b.right() - 6, b.cy(), BODY, 9, MUTED);
        }, null);
    }

    private void addPalette(Rows rows, String id, PaletteSetting palette) {
        float pitch = 22;
        int perLine = Math.clamp((int) (rows.width / pitch), 1, 8);
        float w = rows.width / Math.min(perLine, Math.max(1, palette.swatchesArgb().length));
        for (int i = 0; i < palette.swatchesArgb().length; i++) {
            int value = i, color = palette.swatchesArgb()[i];
            Box slot = new Box(rows.x + (i % perLine) * w, rows.y + (i / perLine) * pitch, w, pitch);
            rows.add(id + "/" + i, slot, (b, hover, focus) -> {
                var r = Ui.renderer();
                float grow = rows.list.motion.hover(id + "/" + value, hover) * .8f;
                r.circle(b.cx(), b.cy(), Math.min(7 + grow, w / 2 - 2), color);
                if (palette.get().getAsInt() == value) {
                    int light = (color >> 16 & 255) * 3 + (color >> 8 & 255) * 6 + (color & 255);
                    checkMark(b.cx(), b.cy(), light > 1420 ? 0xFF20151E : TEXT);
                }
            }, () -> palette.set().accept(value));
        }
        rows.y += (palette.swatchesArgb().length + perLine - 1) / perLine * pitch + 4;
    }

    private void addBinding(Rows rows) {
        String name = module.name();
        boolean hold = HoldKeys.isHold(name);
        String label = hold ? "Hold key" : "Toggle key";
        boolean assigned = MenuCatalog.keyName(module) != null;
        String value = binding ? "Press a key" : Objects.requireNonNullElse(MenuCatalog.keyName(module), "Set key");
        var row = rows.next(27);
        boolean canClear = !binding && assigned;
        rows.add("details/key", new Box(row.x(), row.y(), row.w() - (canClear ? 23 : 0), 25), (b,h,f) -> {
            float w = Math.min(b.w() * .56f, Math.max(34, Ui.text().width(Words.text(value), BODY, 10) + 15));
            text(fit(label, BODY, 10.3f, b.w() - w - 13), b.x() + 6, b.cy(), BODY, 10.3f, TEXT);
            var r = Ui.renderer();
            r.roundedRect(b.right() - w - 2, b.y() + 2, w, 20, 4, binding ? ClubMenuScreen.menuSelection() : FIELD);
            r.border(b.right() - w - 2, b.y() + 2, w, 20, 4, .7f, binding || h ? ClubMenuScreen.menuAccent() : LINE);
            center(fit(value, BODY, 10, w - 6), b.right() - w / 2 - 2, b.cy(), BODY, 10, TEXT);
        }, () -> {
            if (binding) cancelBinding();
            else { binding = true; keyFeedback = null; }
        });
        if (canClear)rows.add("details/clear-key",new Box(row.right()-22,row.y(),22,24),
                (b,h,f)->center("×",b.cx(),b.cy(),BODY,13,h?ClubMenuScreen.menuAccent():MUTED),()->{
                    HoldKeys.set(name,null);
                    keyFeedback="Key cleared.";
                });
    }

    String keyNotice(){
        String key=HoldKeys.boundKey("Zoom");
        if(key==null)return Words.text("Assign a key to enable zoom.");
        String other=KeyConflicts.other(key);
        if(other==null)return null;
        return KeyConflicts.saveToolbar(other)?tr("В творческом режиме эта клавиша сохраняет панель.","Also saves hotbars in Creative mode.")
           :tr("Также назначено на ","Also used by ")+other+".";
    }

    private void reset() {
        long now = System.nanoTime();
        if (confirmUntil <= now) {
            confirmUntil = now + 3_000_000_000L;
            return;
        }
        restoreDefaults();
    }

    private void restoreDefaults() {
        confirmUntil = 0;
        module.reset().run();
        if ("Toggle Sprint".equals(module.name())) ModuleBinds.set(module.name(), null);
        // Module parameters and key assignments have separate lifetimes.
        choice = null;
    }


    private static void actionSurface(Box b, float hot, boolean primary, boolean armed) {
        var r = Ui.renderer();
        int fill = primary ? ClubMenuScreen.menuSelection() : FIELD;
        int line = armed ? WARN : primary ? ClubMenuScreen.menuColor(0x55FFACC7,0x55CEB8EE) : LINE;
        r.roundedRect(b.x() + 2, b.y() + 2, b.w() - 4, b.h() - 4, 4,
                Color.lerp(fill, primary ? ClubMenuScreen.menuColor(0x59FF99BA,0x59C1AEF0) : ClubMenuScreen.menuHover(), hot));
        r.border(b.x() + 2, b.y() + 2, b.w() - 4, b.h() - 4, 4, .6f, Color.lerp(line, ClubMenuScreen.menuAccent(), hot));
    }

    private static final class Rows {
        final MenuList list;
        final float x, width;
        float y;

        Rows(MenuList list) { this(list, list.bounds()); }

        Rows(MenuList list, Box bounds) {
            this.list = list;
            x = bounds.x();
            y = bounds.y() + 2;
            width = bounds.w();
        }

        Box next(float height) {
            var box = new Box(x, y, width, height);
            y += height;
            return box;
        }

        void add(String id, Box box, MenuList.Paint render, Runnable action) {
            list.add(id, box, render, action);
        }

        void paragraph(String message, int color) {
            List<String> lines = Ui.text().wrap(Words.text(message), BODY, 9.6f, width - 12);
            float lineHeight = 13;
            add(null, next(lines.size() * lineHeight + 5), (b, hover, focus) -> {
                for (int i = 0; i < lines.size(); i++)
                    text(lines.get(i), b.x() + 6, b.y() + 7 + i * lineHeight, BODY, 9.6f, color);
            }, null);
        }

        void label(String title, int color) {
            add(null, next(21), (b, h, f) -> text(fit(title, BODY, 9.9f, b.w() - 12),
                    b.x() + 6, b.cy(), BODY, 9.9f, color), null);
        }

        void position(String id, ActionSetting action) {
            add(id, next(26), (b,h,f) -> {
                var r = Ui.renderer();
                float hot = list.motion.hover(id, h || f);
                int ink = Color.lerp(ClubMenuScreen.menuAccent(), TEXT, hot);
                r.roundedRect(b.x()+5, b.y()+1, b.w()-10, 24, 5, FIELD);
                r.border(b.x()+5, b.y()+1, b.w()-10, 24, 5, .65f, Color.lerp(LINE, ClubMenuScreen.menuAccent(), hot));
                float x = b.x()+18, y = b.cy();
                for (int k = -1; k <= 1; k += 2) {
                    r.line(x, y, x + k*4, y, .9f, ink);
                    r.line(x, y, x, y + k*4, .9f, ink);
                    for (int j = -1; j <= 1; j += 2) {
                        r.line(x+k*4, y, x+k*2.6f, y+j*1.35f, .85f, ink);
                        r.line(x, y+k*4, x+j*1.35f, y+k*2.6f, .85f, ink);
                    }
                    r.line(b.right()-20, y+3*k, b.right()-17, y, 1, ink);
                }
                text(action.label(), x + 10, y, BODY, 9.6f, ink);
            }, action.action());
        }

        void button(String id, Box box, String label, Runnable action) {
            add(id, box, (b, hover, focus) -> {
                float hot = list.motion.hover(id, hover);
                boolean armed = label.startsWith("Confirm ");
                actionSurface(b, hot, false, armed);
                center(fit(label, BODY, 9.5f, b.w() - 14), b.cx(), b.cy(), BODY, 9.5f,
                        armed ? WARN : Color.lerp(MUTED, TEXT, hot));
            }, action);
        }

        void effect(String id, String label, BooleanSupplier get, Runnable action) {
            if (!ClubConfig.get().menuLite) {
                toggle(id,label,get,()->{
                    if(ClubConfig.readOnlyReason()==null){action.run();ClubConfig.save();}
                });
                return;
            }
            add(null,next(ROW),(b,hover,focus)->{
                text(label,b.x()+6,b.cy(),BODY,10.2f,MUTED);
                right(tr("Выкл.","Off"),b.right()-7,b.cy(),BODY,9.3f,MUTED);
                rule(b);
            },null);
        }

        void toggle(String id, String label, BooleanSupplier get, Runnable action) {
            add(id, next(ROW), (b, hover, focus) -> {
                text(fit(label, BODY, 10.2f, b.w() - 45), b.x() + 6, b.cy(), BODY, 10.2f, TEXT);
                boolean on = get.getAsBoolean();
                MenuCards.paintSwitch(list, id, new Box(b.right() - 47, b.y() + 1, 42, b.h() - 2), on, hover);
                rule(b);
            }, action);
        }

        void group(String id, String label, long total, boolean selected, Runnable action) {
            add(id, next(ROW), (b, hover, focus) -> {
                var r = Ui.renderer();
                if (selected) {
                    r.circle(b.x() + 2.5f, b.cy(), 1.35f, ClubMenuScreen.menuAccent());
                }
                text(fit(label, BODY, 9.9f, b.w() - 35), b.x() + 7, b.cy(), BODY, 9.9f, selected || hover ? TEXT : MUTED);
                right(String.valueOf(total), b.right() - 5, b.cy(), BODY, 9.7f, MUTED);
            }, action);
        }

        void value(String id, String label, String value, boolean arrow, Runnable action) {
            add(id, next(ROW), (b, hover, focus) -> {
                float rightEdge = b.right() - (arrow ? 22 : 8);
                String v = fit(value, BODY, 9.9f, b.w() * .52f);
                float leftWidth = rightEdge - Ui.text().width(v, BODY, 9.9f) - b.x() - 14;
                text(fit(label, BODY, 10.2f, leftWidth), b.x() + 6, b.cy(), BODY, 10.2f, TEXT);
                float hot = list.motion.hover(id, hover);
                right(v, rightEdge, b.cy(), BODY, 9.9f, Color.lerp(ClubMenuScreen.menuAccent(), TEXT, hot));
                if (arrow) chevron(b.right() - 10 + hot * 1.5f, b.cy(), MUTED);
                rule(b);
            }, action);
        }

        private static void rule(Box b) {
            Ui.renderer().rect(b.x() + 6, b.bottom() - .55f, b.w() - 12, .55f, RULE);
        }
    }
}
