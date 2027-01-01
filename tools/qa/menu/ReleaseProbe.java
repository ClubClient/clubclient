package club.qa;

import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.loader.api.FabricLoader;

/** Separate local test mod. No Minecraft or Club classes on the compiler classpath. */
public final class ReleaseProbe implements ClientModInitializer {
    private int ticks, loaded;
    private Object menu;
    private boolean done,requestedWorld;
    private Path jar;

    @Override public void onInitializeClient() {
        try {
            var loader = FabricLoader.getInstance();
            if (loader.isDevelopmentEnvironment()) throw new IllegalStateException("development runtime");
            jar = loader.getModContainer("club").orElseThrow().getOrigin().getPaths().getFirst().toRealPath();
            if (!Files.isSameFile(jar, Path.of("mods", System.getProperty("qa.jar"))))
                throw new IllegalStateException("wrong Club origin " + jar);
            String api = "net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents";
            Object event = Class.forName(api).getField("END_CLIENT_TICK").get(null);
            var end = Class.forName(api + "$EndTick");
            Object handler = Proxy.newProxyInstance(end.getClassLoader(), new Class<?>[]{end}, (p, method, args) -> {
                if (method.getDeclaringClass() == Object.class) return method.invoke(this, args);
                tick(args[0]);
                return null;
            });
            Class.forName("net.fabricmc.fabric.api.event.Event").getMethod("register", Object.class).invoke(event, handler);
        } catch (Exception e) { throw new IllegalStateException(e); }
    }

    static Object call(Object o,String name,Object... args) throws Exception {
        var type=o instanceof Class ? (Class<?>)o : o.getClass();
        for(;type!=null;type=type.getSuperclass()) for(var m:type.getDeclaredMethods())if(m.getName().equals(name)&&m.getParameterCount()==args.length){
            m.setAccessible(true);
            try{return m.invoke(o instanceof Class?null:o,args);}catch(IllegalArgumentException ex){}
        }
        throw new IllegalStateException(o+" / "+name);
    }
    static Object field(Object o,String name)throws Exception{
        var f=o.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(o);
    }
    static void report(String text) throws Exception{
        Files.writeString(Path.of("steps.txt"),text+"\n",java.nio.file.StandardOpenOption.CREATE,java.nio.file.StandardOpenOption.APPEND);
    }
    static void require(boolean valid,String message)throws Exception{
        if(!valid)throw new IllegalStateException(message);
    }
    private Object client;
    private void show(Object screen)throws Exception{
        client.getClass().getMethod("method_1507", Class.forName("net.minecraft.class_437")).invoke(client,screen);
    }
    private Object screen()throws Exception{return client.getClass().getField("field_1755").get(client);}
    private Object makeMenu()throws Exception{
        menu=Class.forName("com.club.ui.menu.ClubMenuScreen").getConstructor().newInstance();show(menu);return menu;
    }
    // Send a game-local pointer event so the cursor doesn't obscure the centre ornament.
    private void parkPointer() throws Exception {
        Object window=client.getClass().getMethod("method_22683").invoke(client);
        Object pointer=client.getClass().getField("field_1729").get(client);
        call(pointer,"method_1600",call(window,"method_4490"),72.0,630.0);
    }
    private void shot(String label)throws Exception{
        Object fb=client.getClass().getMethod("method_1522").invoke(client);
        if("1.21.11".equals(System.getProperty("qa.game")))
            call(Class.forName("net.minecraft.class_318"),"method_22690",new java.io.File("."),label+".png",fb,1,
             (java.util.function.Consumer<Object>)(t)->{});
        else if("1.16.5".equals(System.getProperty("qa.game"))){
            var window=call(client,"method_22683");
            call(Class.forName("net.minecraft.class_318"),"method_22690",new java.io.File("."),label+".png",
                 call(window,"method_4489"),call(window,"method_4506"),fb,(java.util.function.Consumer<Object>)(t)->{});
        }
        else call(Class.forName("net.minecraft.class_318"),"method_22690",new java.io.File("."),label+".png",fb,
             (java.util.function.Consumer<Object>)(t)->{});
        report("screen "+label);
    }
    private double[] point(String id)throws Exception{
        var p=(double[])call(menu,"controlPoint",id);
        require(p!=null,"Missing "+id+" selected="+call(menu,"selectedModuleName"));
        return p;
    }
    private void click(String id)throws Exception{
        double[] p=point(id);
        call(menu,"click",p[0],p[1],0);call(menu,"release",0);call(menu,"layout");
    }
    private void key(int code)throws Exception{call(menu,"press",code,0,0);call(menu,"releasedKey",code);call(menu,"layout");}
    private void finish()throws Exception{
        var config=Class.forName("com.club.config.ClubConfig");
        require(call(config,"saveWarning")==null,"save warning");
        Files.writeString(Path.of("release-result.txt"),"PASS packaged "+jar.getFileName()+" development=false world=joined "+System.getProperty("qa.mode")+"\n");
        done=true;client.getClass().getMethod("method_1592").invoke(client);
    }
    private final String[] pages={"","Armor","Animations","Hands","Zoom","Status Effects","Screen Stretch","Hitboxes","Particles","HUD Editor","Settings Transfer"};
    private void tick(Object client) throws Exception {
        if(done)return;
        this.client=client;
        Class<?> mc=client.getClass();
        if(!requestedWorld && "1.16.5".equals(System.getProperty("qa.game")) && screen()!=null
            && mc.getMethod("method_18506").invoke(client)==null && ticks>6){
            requestedWorld=true;
            call(client,"method_29606","ClubSmoke");
            return;
        }
        if(++ticks>4500)throw new IllegalStateException("world timeout");
        if(mc.getField("field_1724").get(client)==null||mc.getField("field_1687").get(client)==null
          ||mc.getMethod("method_18506").invoke(client)!=null)return;
        loaded++;
        try{
            if(loaded<45)return;
            String mode=System.getProperty("qa.mode");
            if(mode.equals("release")&&loaded>=45+16*(pages.length+1)){
                if(fxTick<81){effects(fxTick++);loaded--;return;}
                exercise();return;
            }
            if(mode.equals("screens")||mode.equals("release")){
                int offset=loaded-45, i=offset/16;
                if(mode.equals("release")){
                    if(i==0){
                        if(offset==0){makeMenu();require(!yes(menu.getClass(),"stars"),"default Sakura");}
                        if(offset==3)parkPointer();
                        if(offset==13)shot("Sakura");
                        if(offset==14){
                            key(262);require(yes(menu.getClass(),"stars"),"right switches to Constellation");
                            key(263);require(!yes(menu.getClass(),"stars"),"left switches to Sakura");
                            click("search");call(menu,"type","zoom");key(263);
                            require(!yes(menu.getClass(),"stars"),"search navigation changed theme");
                            key(256);makeMenu();report("PASS-UI arrows, search isolation");
                        }
                        return;
                    }
                    i--;
                    if(i==0&&offset%16==0){click("theme");require(yes(menu.getClass(),"stars"),"theme switch");}
                }
                if(i==pages.length){if(offset%16==14)finish();return;}
                if(offset%16==0) {
                    makeMenu();
                    if(i!=0)click("name/"+pages[i]);
                    if(i==7)click("setting/On player");
                    report("page "+i+" current="+screen().getClass().getSimpleName()+" fit="+call(menu,"detailFits"));
                }
                if(mode.equals("release")&&offset%16==3)parkPointer();
                if(offset%16==13)shot("UI-"+i);
                return;
            }
            exercise();
        }catch(Throwable failure){
            var buffer=new java.io.StringWriter();
            failure.printStackTrace(new java.io.PrintWriter(buffer));report(buffer.toString());done=true;
            mc.getMethod("method_1592").invoke(client);
        }
    }
    final String[] keys={"Animations","Hands","Zoom","Low Shield","No Bobbing","No Hurt Cam","FPS","Armor","Status Effects","Target Info","Hit Distance","HUD Editor","Screen Stretch","Fullbright","Hit Outline","Small Totem","No Fire Overlay","Particles","Toggle Sprint","Sprint Indicator","Hitboxes","Saturation","Shulker Tooltip","Wear Alert","Settings Transfer","Background FPS"};
    private Object mod;
    boolean before,simple;
    private static double dim(Object b,String id)throws Exception{return ((Number)call(b,id)).doubleValue();}
    private static boolean yes(Object target,String id)throws Exception{return (boolean)call(target,id);}
    private static double n(Object o,String id)throws Exception{return ((Number)field(o,id)).doubleValue();}
    private void number(String id,String text)throws Exception{click("setting/"+id);require((boolean)call(menu,"type",text),"type "+id);key(257);}
    private void window(String id)throws Exception{
        Object box=field(menu,"contextBox"),frame=field(menu,"frame");
        require(box!=null&&dim(box,"x")>=dim(frame,"x")&&dim(box,"y")>=dim(frame,"y")&&dim(box,"right")<=dim(frame,"right")&&dim(box,"bottom")<=dim(frame,"bottom"),"panel "+id+" "+box+" "+frame);
        if(!id.equals("Particles"))require(yes(menu,"detailFits"),"clipped "+id+" "+box);
        point("popup/close");
    }
    private void hud(boolean select)throws Exception{
        var hud=screen();
        require(hud.getClass().getSimpleName().equals("HudEditorScreen"),"HUD");
        if(select)call(hud,"selectForHarness","FPS");
        var selected=call(field(hud,"canvas"),"selected");
        require(selected!=null,"missing HUD selection");
        require((boolean)call(hud,"onKeyPressed",262,0,0),"HUD move");
        require((boolean)call(hud,"onKeyPressed",90,0,2),"HUD undo");
    }
    private int fxTick;
    private void effects(int t) throws Exception {
        var config=Class.forName("com.club.config.ClubConfig");
        var c=call(config,"get");
        if(t==0) {
            makeMenu();parkPointer();
            require(yes(c,"animateMenu") && yes(c,"showMenuDecorations") && yes(c,"blurMenu"),"old defaults");
            if(yes(menu.getClass(),"stars"))click("theme");
        }
        if(t==12){click("appearance");window("Appearance");}
        if(t==21){parkPointer();shot("Appearance");}
        if(t==23){
            click("view/decor");require(!yes(c,"showMenuDecorations")&&yes(c,"animateMenu")&&yes(c,"blurMenu"),"decor");
            click("view/decor");click("view/blur");
            require(yes(c,"showMenuDecorations")&&yes(c,"animateMenu")&&!yes(c,"blurMenu"),"blur");
            click("view/motion");require(!yes(c,"animateMenu"),"motion");
            click("view/lite");window("Lite");
            require(!yes(c,"animateMenu")&&!yes(c,"showMenuDecorations")&&!yes(c,"blurMenu"),"lite");
            require(call(menu,"controlPoint","view/blur")==null,"inactive switches");
        }
        if(t==27){shot("LiteSettings");}
        if(t==29){key(256);require(call(menu,"selectedModuleName")==null,"instant exit");parkPointer();}
        if(t==36)shot("Lite");
        if(t==38) {
            var p=point("theme");call(menu,"click",p[0],p[1],1);call(menu,"release",1);call(menu,"layout");
            window("RMB");require("Appearance".equals(call(menu,"selectedModuleName")),"logo shortcut");
            click("view/lite");require(!yes(c,"animateMenu")&&yes(c,"showMenuDecorations")&&!yes(c,"blurMenu"),"restored choices");
            click("view/blur");click("view/motion");
            require(yes(c,"animateMenu")&&yes(c,"showMenuDecorations")&&yes(c,"blurMenu"),"restored defaults");
            call(menu,"goBack");call(menu,"layout");
        }
        if(t==47){key(262);}
        if(t==53)shot("Path");
        if(t==54){require(yes(menu.getClass(),"stars"),"animated change");key(263);}
        if(t==55)key(262);
        if(t==64){
            require(yes(menu.getClass(),"stars"),"rapid theme switch");
            call(menu,"focusControl","appearance");key(257);window("keyboard");
            require("Appearance".equals(call(menu,"selectedModuleName")),"keyboard appearance");
        }
        if(t==74)shot("StarSettings");
        if(t==80)report("PASS-UI effects, old defaults, individual controls, lite, restore, right-click, keyboard, rapid theme switch");
    }

    private Object importScreen;
    private double restored;
    private int waited;
    private void verifySound() throws Exception {
        var manager=call(client,"method_1483");
        var type=Class.forName("net.minecraft.class_1145");
        var received=new java.util.ArrayList<String>();
        Object listener=Proxy.newProxyInstance(type.getClassLoader(),new Class<?>[]{type},(proxy,m,args)->{
            if(m.getDeclaringClass()==Object.class)return m.getName().equals("equals")?proxy==args[0]:m.invoke(this,args);
            received.add(String.valueOf(call(args[0],"method_4775")));return null;
        });
        call(manager,"method_4878",listener);
        try {click("quick/Wear Alert");} finally {call(manager,"method_4866",listener);}
        require(received.stream().anyMatch(x->x.endsWith("note_block.pling")),"wear tone "+received);
        report("PASS-UI registered pling on sound manager");
    }

    private void dependency(Object cfg)throws Exception{
        Object hands=field(cfg,"itemView"),swings=field(cfg,"strikes");
        boolean h=(boolean)field(hands,"enabled"),a=(boolean)field(swings,"enabled");
        var style=field(swings,"style");
        if(h)click("toggle/Hands");
        require(!yes(mod,"enabled") && !yes(Class.forName("com.club.modules.itemview.FlatItems"),"active"),"vanilla hand state");
        click("toggle/Animations");
        require(yes(mod,"enabled") && (boolean)field(hands,"enabled") && yes(Class.forName("com.club.modules.itemview.FlatItems"),"active"),"enable items from swings");
        click("toggle/Hands");require(!yes(mod,"enabled"),"swings unavailable with hands off");
        click("toggle/Hands");require(yes(mod,"enabled")&&style.equals(field(swings,"style")),"resume swings");
        if(!a)click("toggle/Animations");
        if(!h)click("toggle/Hands");
        report("PASS-UI linked hands and animations");
    }

    private int errors,widthRetries;
    private long panelOpenedAt;
    private double headerReference=Double.NaN;
    private long headerSample;
    private void checkHeader() throws Exception {
        var art=Class.forName("com.club.ui.menu.MenuCards");
        if(Double.isNaN(headerReference)){
            headerSample=System.nanoTime();
            headerReference=((Number)call(art,"headerSeconds",headerSample)).doubleValue();
        }
        double elapsed=((Number)call(art,"headerSeconds",headerSample+7200000000L)).doubleValue();
        require(Math.abs(elapsed-headerReference-7.2)<1e-7,"header animation reset");
    }
    private void exercise() throws Exception {
        var config=Class.forName("com.club.config.ClubConfig");
        var cfg=call(config,"get");
        String mode=System.getProperty("qa.mode");
        if(mode.equals("restart")){
            require((boolean)field(cfg,"constellation"),"constellation persisted");
            require((boolean)field(cfg,"menuLite") && !(boolean)field(cfg,"menuBlur") && (boolean)field(cfg,"menuDecorations"),"appearance persisted");
            require(!yes(cfg,"animateMenu") && !yes(cfg,"blurMenu") && !yes(cfg,"showMenuDecorations"),"lite persisted");
            report("PASS-UI appearance after restart");
            String actual=(String)call(config,"exportSettings");
            Files.writeString(Path.of("after.txt"),actual);
            require(Math.abs(n(field(cfg,"zoom"),"factor")-3.5)<.01,"zoom persisted");
            makeMenu();click("name/Zoom");window("Zoom");
            report("saved settings reloaded, constellation=true zoom=3.5");finish();return;
        }
        int count=mode.equals("legacy")||java.util.Set.of("1.16.5","1.20.1","1.21","1.21.1").contains(System.getProperty("qa.game",""))?26:25;
        int offset=loaded-45-(mode.equals("release")?16*(pages.length+1):0),index=offset/3,r=index/count,i=index%count;
        if(importScreen!=null){
            if((boolean)field(importScreen,"writing") && ++waited<200){loaded--;return;}
            require(field(importScreen,"pending")==null && !((boolean)field(importScreen,"writing")),"import timed out");
            require(Math.abs(n(field(cfg,"zoom"),"factor")-restored)<.001,"profile not restored "+field(importScreen,"status"));
            try(var backups=Files.list(Path.of("config/club-backups"))){
                require(backups.anyMatch(Files::isRegularFile),"backup missing");
            }
            report("PASS-UI confirmed settings restore and backup");
            importScreen=null;waited=0;
        }
        if(r>=10){
            makeMenu();click("name/Zoom");number("Strength","3.5");call(menu,"goBack");call(config,"save");
            if(mode.equals("release")){
                makeMenu();click("appearance");click("view/blur");click("view/lite");call(menu,"goBack");call(config,"save");
            }
            Files.writeString(Path.of("before.txt"),(String)call(config,"exportSettings"));
            require(errors==0,"errors="+errors);
            report("PASS-UI header time across module clicks, HUD returns and repeated screens");
            finish();return;
        }
        String id=keys[i];
        try{
            if(offset%3==0){
                mod=null;makeMenu();call(menu,"layout");
                checkHeader();
                if(i==0){
                    boolean expected=r%2==1;
                    if((boolean)field(cfg,"constellation")!=expected)click("theme");
                    require((boolean)field(cfg,"constellation")==expected,"appearance");
                    report("THEME "+(r+1)+" "+(expected?"Constellation":"Sakura"));
                }
                var names=(java.util.Set<?>)call(menu,"catalogKeys");
                require(names.contains(id),"missing catalog "+id);
                var frame=field(menu,"frame");
                require(dim(frame,"x")>=-1&&dim(frame,"y")>=-1,"frame "+frame);
                for(Object m:(java.util.List<?>)field(menu,"visibleModules"))if(id.equals(call(m,"name")))mod=m;
                if(i==25)mod=field(menu,"capModule");
                simple=!(i==6 && count==26)&&java.util.Set.of(3,4,5,6,9,10,13,14,15,16,18,19,21,22,23).contains(i);
                if(i<24)require(mod!=null,"row not visible "+id);
                if(i==0)dependency(cfg);
                if(i!=25&&mod!=null&&yes(mod,"hasToggle")){
                    before=yes(mod,"enabled");
                    click("toggle/"+id);require(yes(mod,"enabled")!=before,"switch");
                    click("toggle/"+id);require(yes(mod,"enabled")==before,"switch restore");
                }
                require(call(menu,"controlPoint","cap")==null,"orphan FPS header control");
                click(i==25?"name/FPS":"name/"+id);
                panelOpenedAt=System.nanoTime();
                checkHeader();
                if(simple)require(yes(mod,"enabled")!=before,"direct row");
                else if(i!=11&&i!=24)window(id);
                return;
            }
            if(offset%3==2){
                if(java.util.Set.of(6,7,8,9,10,11,19).contains(i)){
                    if(dim(call(field(screen(),"canvas"),"selected"),"width")<=0&&widthRetries++<12){loaded--;return;}
                    widthRetries=0;
                    hud(false);
                }
                report("PASS "+(r+1)+" "+id);return;
            }
            if((i==12||i==25)&&System.nanoTime()-panelOpenedAt<210_000_000L){loaded--;return;}
            checkHeader();
            var d=field(menu,"details");
            if(simple){click("name/"+id);require(yes(mod,"enabled")==before,"row restore");}
            switch(i){
                case 0->{
                    var styles=(Object[])field(d,"paths");var name=((Enum<?>)styles[r%styles.length]).name();
                    click("motion/style");click("move/"+name);
                    require(name.equals(field(field(cfg,"strikes"),"style")),"motion style");
                    for(String x:new String[]{"Tempo","Travel","Frame"})click("setting/"+x);
                    click("preview/play");click("preview/flip");click("details/reset");
                    require(Math.abs(n(field(cfg,"strikes"),"tempo")-1)<.01,"tempo reset");
                    key(72);
                }
                case 1->{
                    var view=field(cfg,"itemView");
                    click("side/change");click("side/change");click("setting/Scale");
                    number("Spread","0.1");number("Lift","0.1");number("Tilt","12");
                    var right=field(view,"right");
                    require(Math.abs(n(right,"x")-.1)<.001&&n(right,"tilt")==12,"hands text");
                    click("side/copy");require(n(field(view,"left"),"tilt")==12,"copy");click("side/undo");
                    double[] p=point("preview/scene");call(menu,"click",p[0]+5,p[1],0);
                    call(menu,"drag",p[0]+12,p[1]-3,0);call(menu,"release",0);
                    require(n(right,"x")>.101,"drag hands");click("side/reset");click("side/undo");key(72);
                }
                case 2->{
                    click("details/key");require(yes(d,"capturing"),"capture");key(256);require(!yes(d,"capturing"),"cancel");
                    number("Strength",r%2==0?"5,5":"4");require(Math.abs(n(field(cfg,"zoom"),"factor")-(r%2==0?5.5:4))<.001,"strength");
                    click("setting/Smoothness");click("details/reset");
                }
                case 6->{click(count==26?"fps/position":"quick/FPS");}
                case 9,10,19->{click("quick/"+id);}
                case 7,8->{
                    int val=r%2;
                    if(i==7){click("setting/Value");click("setting/Value/"+val);require((boolean)field(field(cfg,"hud"),"armorPercent")== (val==0),"armor value");}
                    click("setting/Layout");click("setting/Layout/"+val);
                    require(i==7?n(field(cfg,"hud"),"armorLayout")==val:(boolean)field(field(cfg,"hud"),"potionHorizontal")==(val==1),"layout");
                    click("setting/Position & size");
                }
                case 11->call(screen(),"selectForHarness","FPS");
                case 12->{
                    click("setting/Preset/"+r%6);
                    require(field(field(cfg,"screenStretch"),"preset").equals(new String[]{"R4_3","R16_9","R16_10","R21_9","R32_9","AUTO"}[r%6]),"preset wanted="+r%6+" actual="+field(field(cfg,"screenStretch"),"preset")+" point="+java.util.Arrays.toString(point("setting/Preset/"+r%6)));
                }
                case 13,18->{click("quick/"+id);require(yes(d,"capturing"),"bind");key(256);require(!yes(d,"capturing"),"cancel");}
                case 17->{
                    click("particles/group");click("particles/group/COMBAT");
                    var filtered=(java.util.List<?>)field(d,"filtered");
                    require(filtered.size()>1&&filtered.size()<10,"group");
                    var hidden=(java.util.Collection<?>)field(field(cfg,"particles"),"hidden");
                    int size=hidden.size();click("particle/minecraft:crit");require(hidden.size()!=size,"particle");click("particle/minecraft:crit");
                    var original=new java.util.HashSet<>(hidden);
                    click("particles/hide");
                    var allHidden=new java.util.HashSet<>(hidden);
                    require(allHidden.containsAll(original),"group hide affected another group");
                    click("particles/show");
                    require(hidden.size()+filtered.size()==allHidden.size(),"group show");
                    click("particles/undo");require(allHidden.equals(new java.util.HashSet<>(hidden)),"undo");
                    for(Object particle:filtered){
                        if(!original.contains(particle.toString())&&!original.contains(particle))click("particle/"+particle);
                    }
                    require(original.equals(new java.util.HashSet<>(hidden)),"restore particles");
                    click("particles/group");click("particles/all");click("search");call(menu,"type","totem");call(menu,"layout");
                    require(((java.util.List<?>)field(d,"filtered")).size()==1,"particle search");
                }
                case 20->{
                    for(String x:new String[]{"On player","Default"}){click("setting/"+x);click("setting/"+x+"/"+(r%8));}
                    number("Player line width","2.5");click("setting/Clean lines");click("details/reset");
                }
                case 23->{verifySound();require(n(menu,"signalAt")>0,"signal");}
                case 24->{
                    var transfer=screen();require(transfer.getClass().getSimpleName().equals("SettingsTransferScreen"),"transfer");
                    call(transfer,"reviewImport","broken");require(field(transfer,"pending")==null,"reject invalid");
                    restored=n(field(cfg,"zoom"),"factor");
                    var saved=(String)call(config,"exportSettings");
                    field(cfg,"zoom").getClass().getField("factor").setFloat(field(cfg,"zoom"),7.5f);
                    call(transfer,"reviewImport",saved);require(field(transfer,"pending")!=null,"profile review");
                    call(transfer,"cancelReview");require(field(transfer,"pending")==null&&Math.abs(n(field(cfg,"zoom"),"factor")-7.5)<.001,"cancel import");
                    call(transfer,"reviewImport",saved);
                    call(transfer,"confirmImport");importScreen=transfer;
                }
                case 25->{
                    var hud=field(cfg,"hud");
                    Object counter=field(hud,"info");
                    boolean cap=yes(mod,"enabled");
                    click("fps/limit");
                    require(yes(mod,"enabled")!=cap && field(hud,"info").equals(counter),"independent background limit");
                    click("fps/limit");
                    require(yes(mod,"enabled")==cap && field(hud,"info").equals(counter),"restore limit, preserve HUD");
                    number("Cap","35");
                    if(r==0)shot("FPS-settings");
                    require(n(field(cfg,"perf"),"backgroundFps")==35,"cap");click("fps/reset");require(n(field(cfg,"perf"),"backgroundFps")==15,"cap reset");
                }
            }
            }
        catch(Throwable failure){
            for(Throwable t=failure;t!=null;t=t.getCause())report("FAIL "+(r+1)+" "+id+" "+t+" "+t.getStackTrace()[0]);
            errors++;loaded+=2-offset%3;if(r==0&&index==count-1||errors>30)throw failure;
        }
    }
}
