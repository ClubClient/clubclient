"""Generate the client compatibility sources for the 0.1.8 Fabric ports."""
import re
import sys
from pathlib import Path

def section(s, start, end, replacement):
    a=s.index(start)
    b=s.index(end,a+len(start))
    return s[:a]+replacement+s[b:]

def common(name,s):
    if name=='ClubClient':
        s=section(s,'        if ("recovery-check".equals','        return;', '')
        s=section(s,'        if (System.getenv("CLUB_HARNESS")','        ClubMod.LOGGER.info("[Club] client initialized"', '')
    return s

def worldEvents(name,s):
    if name in ['HitDistanceTracker','HitOutline','DurabilityAlert']:
        s=s.replace('import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientWorldEvents;','')
        s=re.sub(r'(?:net\.fabricmc\.fabric\.api\.client\.event\.lifecycle\.v1\.)?ClientWorldEvents\.AFTER_CLIENT_WORLD_CHANGE.register\(\s*\(client, world\) -> clear\(\)\);','''var lastWorld = new java.util.concurrent.atomic.AtomicReference<net.minecraft.client.world.ClientWorld>();
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.START_CLIENT_TICK.register(client -> {
            if(lastWorld.getAndSet(client.world)!=client.world)clear();
        });''',s)
    return s

def classic(name,s):
    if name=="ClubConfig":s=s.replace("!rawHud.isEmpty()","rawHud.size()!=0")
    if name=='MixinEntityRenderDispatcher':
        s=section(s,'    @Shadow','    @Inject(method = "renderHitbox"','')
        s=s.replace('float tickDelta, float red, float green, float blue, CallbackInfo ci','float tickDelta, CallbackInfo ci')
        s=section(s,'            drawVector(matrices, vertices, new Vector3f', '        }\n        ci.cancel();','''            Vec3d dir=entity.getRotationVec(tickDelta);
            var pos=matrices.peek();
            float eye=entity.getStandingEyeHeight();
            for(int i=0;i<2;i++) vertices.vertex(pos.getPositionMatrix(),(float)dir.x*2*i,eye+(float)dir.y*2*i,(float)dir.z*2*i)
                    .color(0,0,255,255).normal(pos.getNormalMatrix(),(float)dir.x,(float)dir.y,(float)dir.z).next();
''')
    if name=='MixinWorldRendererFrustum':
        s=s.replace('Vec3d pos, Matrix4f view, Matrix4f proj, CallbackInfo ci','net.minecraft.client.util.math.MatrixStack view, Vec3d pos, Matrix4f proj, CallbackInfo ci')
    if name=='MixinInGameHud':
        s=s.replace('net.minecraft.client.render.RenderTickCounter ticks','float ticks')
        s=s.replace('method = "renderFood"', 'method = "renderStatusBars"')
        s=section(s,'    //? if <1.21.5 {','    @Inject(method = "renderHealthBar"', '''    @ModifyArgs(method = "renderStatusBars", at = @At(value = "INVOKE", ordinal = 3,
            target = "Lnet/minecraft/client/gui/DrawContext;drawTexture(Lnet/minecraft/util/Identifier;IIIIII)V"))
    private void club$foodIcon(Args args) {
        if (ClubConfig.get().saturation) SaturationRender.foodIcon(args.get(1),args.get(2));
    }

''')
        s=s.replace('HeartType;IIZZZ)V','HeartType;IIIZZ)V')
        s=s.replace('DrawContext ctx, PlayerEntity player, int top, int right, CallbackInfo ci) {','DrawContext ctx, CallbackInfo ci) {\n        var player=net.minecraft.client.MinecraftClient.getInstance().player;\n        if(player==null)return;')
        s=s.replace('onRenderFood(ctx, player, top, right)','onRenderFood(ctx,player,0,0)')
    # 1.20.1 uses NBT instead of components.
    if name=='MixinItemStackShulkerTooltip':
        s=re.sub(r'import net.minecraft.component.*\n','',s)
        s=section(s,'            ContainerComponent container','                var out =','''            var container=stack.getSubNbt("BlockEntityTag");
            if (club$gridItems()==null) {
''')
        s=s.replace(' || !stack.contains(DataComponentTypes.CONTAINER)','')
        s=section(s,'        ContainerComponent container','        return items;', '''        var data=stack.getSubNbt("BlockEntityTag");
        if (data==null || !data.contains("Items",9)) return null;
        DefaultedList<ItemStack> items=DefaultedList.ofSize(27,ItemStack.EMPTY);
        net.minecraft.inventory.Inventories.readNbt(data,items);
        if(items.stream().allMatch(ItemStack::isEmpty))return null;
''')
    s=s.replace('net.minecraft.item.tooltip.TooltipData','net.minecraft.client.item.TooltipData')
    if name=='FoodHelper':
        s=re.sub(r'import net.minecraft.component.*\n','',s)
        s=section(s,'        //? if >=1.21.2', '        return f != null', '''        var f=stack.getItem().getFoodComponent();
''') if '//? if >=1.21.2' in s else s.replace('var f = stack.get(DataComponentTypes.FOOD);','var f=stack.getItem().getFoodComponent();')
        s=s.replace('FoodComponent f =','var f =').replace('private static FoodComponent food','private static net.minecraft.item.FoodComponent food')
        s=s.replace('stack.get(DataComponentTypes.FOOD)','stack.getItem().getFoodComponent()').replace('f.nutrition()','f.getHunger()').replace('f.saturation()','(2f*f.getHunger()*f.getSaturationModifier())')
    if name=='FlatItems':
        s=s.replace(' || s.contains(net.minecraft.component.DataComponentTypes.MAP_ID)','').replace(' || stack.isOf(Items.MACE)','')
        s=s.replace('stack.contains(net.minecraft.component.DataComponentTypes.FOOD)','stack.isFood()')
    if name=='SaturationRender':
        s=s.replace('getMaxUseTime(player)','getMaxUseTime()').replace(' || main.isOf(net.minecraft.item.Items.WIND_CHARGE)','')
    if name=='ClubClient': s=s.replace('(stack, ctx, type, lines)','(stack, ctx, lines)')
    if name in ['HitDistanceTracker','HitOutline','DurabilityAlert']:
        s=s.replace('import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientWorldEvents;','')
        s=re.sub(r'(?:net\.fabricmc\.fabric\.api\.client\.event\.lifecycle\.v1\.)?ClientWorldEvents\.AFTER_CLIENT_WORLD_CHANGE.register\(\s*\(client, world\) -> clear\(\)\);','''var lastWorld = new java.util.concurrent.atomic.AtomicReference<net.minecraft.client.world.ClientWorld>();
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.START_CLIENT_TICK.register(client -> {
            if(lastWorld.getAndSet(client.world)!=client.world)clear();
        });''',s)
        s=s.replace('ItemStack.areItemsAndComponentsEqual','ItemStack.canCombine')
    if name=='Equip':s=s.replace('ai.getMaterial().getKey().map(k -> k.getValue().getPath()).orElse("")','ai.getMaterial().getName()')
    if name=='PotionHud':s=s.replace('getEffectType().value()','getEffectType()')
    if name=='EffectsElement':
        s=s.replace('type.getKey().map(key -> key.getValue()).orElse(null)','net.minecraft.registry.Registries.STATUS_EFFECT.getId(type)').replace('type.value().getName()','type.getName()')
    if name=='HudZones':
        s=s.replace('network.message.ChatVisibility','client.option.ChatVisibility')
        s=re.sub(r'import net.minecraft.scoreboard.(?:ScoreboardDisplaySlot|number.StyledNumberFormat);\n','',s)
        s=s.replace('ScoreboardEntry','ScoreboardPlayerScore').replace('::value','::getScore').replace('::owner','::getPlayerName')
        s=section(s,'        var slot = team','        if (objective == null) return;', '''        int color=team==null?-1:team.getColor().getColorIndex();
        var objective=color<0?null:board.getObjectiveForSlot(3+color);
        if(objective==null)objective=board.getObjectiveForSlot(1);
''')
        s=s.replace('board.getScoreboardEntries','board.getAllPlayerScores').replace('entry.hidden()','entry.getPlayerName().startsWith("#")')
        s=s.replace('var format = objective.getNumberFormatOr(StyledNumberFormat.RED);','')
        s=s.replace('board.getScoreHolderTeam(entry.owner()), entry.name()','board.getPlayerTeam(entry.getPlayerName()), net.minecraft.text.Text.literal(entry.getPlayerName())')
        s=s.replace('entry.formatted(format)','Integer.toString(entry.getScore())')
    if name in ['SettingsTransferScreen','ClubMenuScreen','HudEditorScreen','RecoveryScreen']:
        s=s.replace('open(FabricLoader.getInstance().getConfigDir())','open(FabricLoader.getInstance().getConfigDir().toFile())') if name in ('SettingsTransferScreen','RecoveryScreen') else s
        s=s.replace('double horizontal, double vertical','double vertical').replace('double x, double y, double vertical) {','double x, double y, double vertical) {\n        double horizontal=0;')
        s=re.sub(r'void renderBackground\(DrawContext (\w+), int \w+, int \w+, float \w+\)',r'void renderBackground(DrawContext \1)',s)
    # Before 1.21 RenderLayer finishes its own BufferBuilder and vertices need next().
    if name in ['MixinHitLayer','HitLayer']:
        s=s.replace('BuiltBuffer','BufferBuilder').replace('outline.draw(buffer);','outline.draw(buffer, com.mojang.blaze3d.systems.RenderSystem.getVertexSorting());')
    if name=='MixinHitDepth':
        s=s.replace('net.minecraft.client.render.BuiltBuffer','net.minecraft.client.render.BufferBuilder.BuiltBuffer').replace('render/BuiltBuffer;', 'render/BufferBuilder$BuiltBuffer;')
    if name=='OutlineBatch':
        s=s.replace('import net.minecraft.client.util.BufferAllocator;','').replace('final BufferAllocator memory = new BufferAllocator(4096);','')
        s=s.replace('new BufferBuilder(memory, layer.getDrawMode(), layer.getVertexFormat());','new BufferBuilder(4096);\n            vertices.begin(layer.getDrawMode(),layer.getVertexFormat());')
        s=s.replace('vertices.endNullable();','vertices;').replace('if (buffer == null) continue;', 'if(buffer.isBatchEmpty())continue;')
        s=s.replace('else layer.outline().draw(buffer);','else layer.outline().draw(buffer, com.mojang.blaze3d.systems.RenderSystem.getVertexSorting());')
        s=s.replace('for (Mesh mesh : pending.values()) mesh.memory.close();','')
    if name=='ExteriorStroke':
        s=s.replace('vertices = Tessellator.getInstance().begin(', 'vertices = Tessellator.getInstance().getBuffer(); vertices.begin(')
        s=re.sub(r'(vertices\.vertex\([^;]+);',r'\1.next();',s)
    return s

def direct(name,s,v):
    if name=='UiShaders':
        texture='MinecraftClient.getInstance().getTextureManager().getTexture(id)'
        if v=='1.21.5':texture='((net.minecraft.client.texture.GlTexture)'+texture+'.getGlTexture())'
        s=Path(__file__).with_name("UiShaders.java.in").read_text(encoding="utf-8").replace('@TEXTURE@','return '+texture+'.getGlId();')
    if name in ('ModernBackend','ModernText','IconBatch'):
        s=re.sub(r'^import (?:net\.minecraft\.client\.(?:render|gl)\.[^;]+|com\.mojang\.blaze3d\.systems\.RenderSystem);$', '',s,flags=re.M)
        s=s.replace('package com.club.ui.backend;', 'package com.club.ui.backend;\nimport com.club.ui.backend.UiShaders.*;')
        s=re.sub(r'RenderSystem\.(enableBlend|defaultBlendFunc|disableCull|enableCull)\(\);','',s)
        s=s.replace('RenderSystem.', 'UiShaders.').replace('BufferRenderer.', 'UiShaders.')
        s=re.sub(r'Tessellator.getInstance\(\).begin\([^;]+\);','UiShaders.begin();',s)
        s=s.replace('private net.minecraft.client.util.BufferAllocator batchAlloc;','private final BufferBuilder reusable=new BufferBuilder();')
        s=re.sub(r'if \(batchAlloc == null\) [^;]+;', '', s)
        s=s.replace('new BufferBuilder(batchAlloc, VertexFormat.DrawMode.QUADS, UiShaders.SHAPE_FORMAT)','reusable.begin()')
        s=s.replace('net.minecraft.client.render.BuiltBuffer built','var built').replace('int previous = UiShaders.getShaderTexture(0);','int previous = 0;')
        s=s.replace('scene.getColorAttachment()', 'scene.intValue()')
    if name=='UiTexture':
        s=s[:s.index('        //? if <1.21.5')]+'''        UiShaders.textured(ctx,image,x,y,w,h,u,v,sw,sh,tw,th,Color.scaleAlpha(tint,Ui.renderer().currentOpacity()));
    }
}
'''
    if name=='GlassBackdrop':
        s=section(s,'import net.minecraft.client.gl.Framebuffer;', 'import net.minecraft.client.gui.DrawContext;', 'import static org.lwjgl.opengl.GL33C.*;\n')
        s=section(s,'    private static Framebuffer copy;', '    static void unavailable', '''    private static boolean failed;
    private static int texture, tw, th;
    private GlassBackdrop() {}
    public static void release(){
        if(texture!=0)glDeleteTextures(texture);
        texture=0;
    }
''')
        s=s.replace('static Framebuffer capture','static Integer capture')
        s=s[:s.index('        try {',s.index('Region area ='))]+'''        int old=glGetInteger(GL_TEXTURE_BINDING_2D);
        int read=glGetInteger(GL_READ_FRAMEBUFFER_BINDING);
        try {
            @READ@
            if (texture==0 || width!=tw || height!=th) {
                release();
                texture=glGenTextures();
                glBindTexture(GL_TEXTURE_2D,texture);
                glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_LINEAR);
                glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_LINEAR);
                glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_S,GL_CLAMP_TO_EDGE);
                glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_T,GL_CLAMP_TO_EDGE);
                glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA8,width,height,0,GL_RGBA,GL_UNSIGNED_BYTE,0L);
                tw=width;th=height;
            } else glBindTexture(GL_TEXTURE_2D,texture);
            glCopyTexSubImage2D(GL_TEXTURE_2D,0,area.left,area.bottom,area.left,area.bottom,area.width(),area.height());
            return texture;
        }catch(Exception e){unavailable(e);return null;}
        finally{
            glBindFramebuffer(GL_READ_FRAMEBUFFER,read);
            glBindTexture(GL_TEXTURE_2D,old);
        }
    }
}
'''
        s=s.replace('@READ@', '''var device=(net.minecraft.client.gl.GlBackend)com.mojang.blaze3d.systems.RenderSystem.getDevice();
            var color=(net.minecraft.client.texture.GlTexture)scene.getColorAttachment();
            glBindFramebuffer(GL_READ_FRAMEBUFFER,color.getOrCreateFramebuffer(device.getFramebufferManager(),scene.getDepthAttachment()));''' if v=='1.21.5' else 'glBindFramebuffer(GL_READ_FRAMEBUFFER,scene.fbo);')
    return s

def newer(name,s,v):
    if name=='Mtx' and v=='1.21.4':
        s=s.replace('Math.floor(x * unitK)','Math.floor(x)').replace('Math.floor(y * unitK)','Math.floor(y)').replace('Math.ceil((x + w) * unitK)','Math.ceil(x+w)').replace('Math.ceil((y + h) * unitK)','Math.ceil(y+h)')
    if name=='MenuOrnaments':s=s.replace('context.getMatrices().rotate(angle);','com.club.compat.Mtx.rotateZ(context,angle);')
    if name in ('MenuExamples','PixelIcons','ClubPointer'):
        s=s.replace('context.drawTexture(ATLAS, origin, origin, CELL, CELL, column * CELL, row * CELL,','context.drawTexture(net.minecraft.client.render.RenderLayer::getGuiTextured, ATLAS,origin,origin,column*CELL,row*CELL,CELL,CELL,')
        s=s.replace('dc.drawTexture(bk.tex(), 0, 0, srcSize, srcSize, 0f, 0f,','dc.drawTexture(net.minecraft.client.render.RenderLayer::getGuiTextured,bk.tex(), 0,0,0f,0f,srcSize,srcSize,')
        s=s.replace('context.drawTexture(SNOW, 0, 0, dstW, dstH, u, v,','context.drawTexture(net.minecraft.client.render.RenderLayer::getGuiTextured,SNOW,0,0,u,v,dstW,dstH,')
        s=s.replace('SHULKER.drawItems(font, x, y, context);','SHULKER.drawItems(font,x,y,SHULKER.getWidth(font),0,context);')
        s=s.replace('net.minecraft.client.gl.RenderPipelines.GUI_TEXTURED,','net.minecraft.client.render.RenderLayer::getGuiTextured,')
    if name=='MixinInGameHud':
        s=s.replace('drawGuiTexture(Lnet/minecraft/util/Identifier;', 'drawGuiTexture(Ljava/util/function/Function;Lnet/minecraft/util/Identifier;')
        s=s.replace('drawGuiTexture(Lcom/mojang/blaze3d/pipeline/RenderPipeline;', 'drawGuiTexture(Ljava/util/function/Function;')
        s=s.replace('SaturationRender.foodIcon(args.get(1), args.get(2))','SaturationRender.foodIcon(args.get(2), args.get(3))')
    if v=='1.21.4':
        if name=='MixinHitTarget':
            s=s.replace('@WrapOperation(method = "render",','@WrapOperation(method = {"getEntitiesToRender", "renderEntities"},',1).replace('@WrapOperation(method = "render",','@WrapOperation(method = "renderEntities",')
        if name=='MixinEntityRenderDispatcher':
            s=section(s,'    @Shadow','    @Inject(method = "renderHitbox"','')
            s=s.replace('            drawVector(', '            net.minecraft.client.render.VertexRendering.drawVector(')
        if name=='MixinLightmapTextureManager':
            s=section(s,'    //? if <1.21.5', '    @Unique private boolean club$white;', '''    @Shadow @Final private net.minecraft.client.gl.SimpleFramebuffer lightmapFramebuffer;
''')
            s=section(s,'            //? if <1.21.5','            club$white = true;', '''            int old=org.lwjgl.opengl.GL11.glGetInteger(org.lwjgl.opengl.GL30.GL_DRAW_FRAMEBUFFER_BINDING);
            org.lwjgl.opengl.GL30.glBindFramebuffer(org.lwjgl.opengl.GL30.GL_DRAW_FRAMEBUFFER,lightmapFramebuffer.fbo);
            try {org.lwjgl.opengl.GL30.glClearBufferfv(org.lwjgl.opengl.GL11.GL_COLOR,0,new float[]{1,1,1,1});}
            finally{org.lwjgl.opengl.GL30.glBindFramebuffer(org.lwjgl.opengl.GL30.GL_DRAW_FRAMEBUFFER,old);}
''')
        if name=='Equip':s=section(s,'        return st.getItem() instanceof net.minecraft.item.ArmorItem ai', '        //?} else', '''        var eq=st.get(net.minecraft.component.DataComponentTypes.EQUIPPABLE);
        return eq==null?"":eq.assetId().map(k->k.getValue().getPath()).orElse("");
''')
        if name=='Img':s=s.replace('img.getColor(x, y)','Integer.reverseBytes(Integer.rotateLeft(img.getColorArgb(x,y),8))').replace('img.setColor(x, y, abgr)','img.setColorArgb(x,y,Integer.reverseBytes(Integer.rotateLeft(abgr,8)))')
        if name=='MixinEntityRenderDispatcher':s=s.replace('WorldRenderer.drawBox','net.minecraft.client.render.VertexRendering.drawBox')
        if name=='OutlineBatch':s=s.replace('width, height, true, false','width, height, true').replace('mask.clear(false)','mask.clear()')
        if name=='ExteriorStroke':
            s=section(s,'import net.fabricmc.fabric.api.client.rendering.v1.CoreShaderRegistrationCallback;', 'import net.minecraft.client.gl.ShaderProgram;', '')
            s=section(s,'    private static ShaderProgram shader', '        var old = RenderSystem.getShader();','''    static void register() {}
    private static final net.minecraft.client.gl.ShaderProgramKey KEY=new net.minecraft.client.gl.ShaderProgramKey(
            Identifier.of("club","core/hit_exterior"),VertexFormats.POSITION,net.minecraft.client.gl.Defines.EMPTY);
    static void draw(Framebuffer outline, Framebuffer mask) {
''')
            s=s.replace('RenderSystem.setShader(() -> shader);','RenderSystem.setShader(KEY);').replace('RenderSystem.setShader(() -> old);','if(old!=null)RenderSystem.setShader(old);else RenderSystem.clearShader();')
    if v=='1.21.5':
        if name=='UiShaders':
            s=s.replace('static int vao,','static int previousFbo,vao,').replace('oldProgram=glGetInteger(GL_CURRENT_PROGRAM);','''oldProgram=glGetInteger(GL_CURRENT_PROGRAM);
        previousFbo=glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
        var scene=MinecraftClient.getInstance().getFramebuffer();
        var device=(net.minecraft.client.gl.GlBackend)com.mojang.blaze3d.systems.RenderSystem.getDevice();
        var color=(net.minecraft.client.texture.GlTexture)scene.getColorAttachment();
        glBindFramebuffer(GL_DRAW_FRAMEBUFFER,color.getOrCreateFramebuffer(device.getFramebufferManager(),scene.getDepthAttachment()));''')
            s=s.replace('glUseProgram(oldProgram);','glUseProgram(oldProgram);glBindFramebuffer(GL_DRAW_FRAMEBUFFER,previousFbo);')
        s=s.replace('GpuTextureView','GpuTexture').replace('AttachmentView()', 'Attachment()')
        if name=='HitPipelines':
            s=s.replace('"DynamicTransforms", UniformType.UNIFORM_BUFFER','"ModelViewMat", UniformType.MATRIX4X4').replace('"Projection", UniformType.UNIFORM_BUFFER','"ProjMat", UniformType.MATRIX4X4').replace('.withSampler("Sampler0")','.withSampler("Sampler0")\n                    .withUniform("ColorModulator",UniformType.VEC4)')
        if name=='ExteriorStroke':s=s.replace('VertexFormats.EMPTY','VertexFormats.POSITION').replace('() -> "Club exterior hit mask", ','')
        if name=='MixinHitDepth':s=s.replace('createRenderPass(Ljava/util/function/Supplier;', 'createRenderPass(').replace('index = 1,','index = 0,').replace('index = 3,','index = 2,')
    return s


def legacy(name,s):
    s=s.replace('SimpleFramebuffer mask', 'Framebuffer mask').replace('ClubMenuScreen.paintDeparture(ctx)', 'ClubMenuScreen.paintDeparture(new com.club.compat.DrawContext(ctx))')
    s=s.replace('.getAttackIndicator().getValue()', '.attackIndicator')
    s=s.replace('hud.getAsJsonObject("origins").keySet().removeIf(id -> {','hud.getAsJsonObject("origins").entrySet().removeIf(keyEntry -> { String id=keyEntry.getKey();')
    s=re.sub(r'\b(local|a|b|expected|raw|json)\.keySet\(\)',r'\1.entrySet().stream().map(java.util.Map.Entry::getKey).toList()',s)
    if name=='RecoveryScreen':
        s=re.sub(r'addDrawableChild\(ButtonWidget\.builder\((.*?)\)\s*\.dimensions\(([^)]+)\).build\(\)\)',r'addButton(new ButtonWidget(\2,\1))',s,flags=re.S)
        s=s.replace('context.drawCenteredTextWithShadow(textRenderer, line, width / 2, y, ClubSurfaces.MUTED);', 'textRenderer.drawWithShadow(context.getMatrices(), line,(width-textRenderer.getWidth(line))/2f,y,ClubSurfaces.MUTED);')
    if name.endswith('Screen'):
        s=s.replace('void render(DrawContext dc, int mx, int my, float tickDelta) {','void render(net.minecraft.client.util.math.MatrixStack matrices,int mx,int my,float tickDelta) {\n        var dc=new DrawContext(matrices);')
        s=s.replace('this::close','this::onClose')
        s=re.sub(r'(?<![\w.])close\(\)','onClose()',s)
    if name=='HitOutline':
        s=s.replace('    public static void init() {','''    private static java.lang.ref.WeakReference<PlayerEntity> candidate=new java.lang.ref.WeakReference<>(null);
    private static long deadline;
    private static int hurt;
    public static void attempt(PlayerEntity target) {
        candidate=new java.lang.ref.WeakReference<>(target);
        deadline=System.nanoTime()+450_000_000L;
        hurt=target.hurtTime;
    }
    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(client->{
            var target=candidate.get();
            if(target==null)return;
            if(client.world!=target.world||System.nanoTime()>deadline||!target.isAlive()){candidate.clear();return;}
            if(target.hurtTime>hurt){candidate.clear();mark(target);}
            hurt=target.hurtTime;
        });''').replace('public static void clear() { hits.clear();','public static void clear() { candidate.clear();hits.clear();')
    if name=='HitDistanceTracker':s=s.replace('return eye.distanceTo(new Vec3d(cx, cy, cz));','return Math.sqrt(eye.squaredDistanceTo(cx,cy,cz));')
    if name=='ClubMod':
        s=s.replace('org.slf4j.LoggerFactory','org.apache.logging.log4j.LogManager').replace('org.slf4j.Logger','org.apache.logging.log4j.Logger').replace('LoggerFactory.getLogger','LogManager.getLogger')
    if name=='ClubClient':
        s=section(s,'        net.fabricmc.fabric.api.client.rendering.v1.TooltipComponentCallback.EVENT.register', '        // Saturation module','')
    if name=='Mtx': s=s.replace('ctx.getMatrices().peek().getPositionMatrix()', 'ctx.model()')
    s=s.replace('net.minecraft.client.gui.DrawContext','com.club.compat.DrawContext')
    s=s.replace('net.minecraft.util.math.RotationAxis.POSITIVE_Z.rotation(', 'net.minecraft.util.math.Vec3f.POSITIVE_Z.getRadialQuaternion(')
    s=s.replace('Identifier.of(', 'new Identifier(').replace('net.minecraft.util.new Identifier(', 'new net.minecraft.util.Identifier(')
    s=re.sub(r'(?:net\.minecraft\.text\.)?Text\.literal\(', 'new net.minecraft.text.LiteralText(',s)
    s=re.sub(r'(?:net\.minecraft\.text\.)?Text\.translatable\(', 'new net.minecraft.text.TranslatableText(',s)
    s=s.replace('JsonParser.parseString(', 'new JsonParser().parse(').replace('com.google.gson.new JsonParser()', 'new com.google.gson.JsonParser()')
    s=s.replace('net.minecraft.registry.Registries','net.minecraft.util.registry.Registry').replace('Registries.', 'Registry.').replace('Identifier.DEFAULT_NAMESPACE','"minecraft"')
    s=s.replace('client.setScreen(', 'client.openScreen(').replace('mc.setScreen(','mc.openScreen(').replace('MinecraftClient.getInstance().setScreen(', 'MinecraftClient.getInstance().openScreen(').replace('shouldPause()', 'isPauseScreen()')
    s=s.replace('getSubNbt(', 'getSubTag(').replace('.getInventory()', '.inventory').replace('NOTE_BLOCK_PLING.value()', 'NOTE_BLOCK_PLING')
    s=s.replace('.getEyePos()', '.getCameraPosVec(1f)').replace('.canHit()', '.isAttackable()')
    s=s.replace('.isRemoved()', '.removed').replace('entity.getWorld()', 'entity.world').replace('mc.player.isUsingSpyglass() || ','')
    s=s.replace('ItemStack.canCombine(', 'ItemStack.areItemsEqual(')
    s=s.replace('effect.isInfinite()', '(effect.getDuration()==Integer.MAX_VALUE)').replace('StatusEffectCategory.HARMFUL', 'StatusEffectType.HARMFUL').replace('effect.getEffectType().getCategory()', 'effect.getEffectType().getType()')
    s=re.sub(r'(\w+)\.isOf\(([\w.]+)\)',r'(\1.getItem()==\2)',s)
    if name=='FlatItems':
        s=s.replace('import net.minecraft.registry.tag.ItemTags;','')
        s=section(s,'boolean tool=stack.isIn(', ';','boolean tool=stack.getItem() instanceof net.minecraft.item.ToolItem || stack.getItem()==Items.TRIDENT')
    if name in ('HitOutline','DurabilityAlert'):s=s.replace('.getId()', '.getEntityId()')
    if name=='BlockEntityCull':s=s.replace('r.getRenderDistance() == 64 && ', '')
    if name=='ParticleCull':s=s.replace('org.joml.Vector3fc look','var look').replace('look.x()','look.getX()').replace('look.y()','look.getY()').replace('look.z()','look.getZ()')
    if name=='Words':s=s.replace('Language.getInstance().get(id, source)', '(Language.getInstance().hasTranslation(id)?Language.getInstance().get(id):source)')
    if name=='Img':s=s.replace('img.getColor(','img.getPixelColor(').replace('img.setColor(','img.setPixelColor(')
    if name=='MsdfAtlas':s=s.replace('getResourceOrThrow(', 'getResource(')
    if name=='PixelIcons':
        s=s.replace('res.isEmpty()', 'res==null').replace('res.get().getInputStream()', 'res.getInputStream()').replace('RenderSystem.setShaderColor(', 'RenderSystem.color4f(')
    if name=='ChatHudAccess':s=s.replace('ChatHudLine.Visible','ChatHudLine<net.minecraft.text.OrderedText>')
    if name=='HudZones':s=s.replace('message.addedTime()','message.getCreationTick()')
    s=s.replace('options.allKeys','options.keysAll')
    s=re.sub(r'\.(forward|back|sprint|left|right|sneak|jump)Key\b',lambda m:'.key'+m[1].capitalize(),s)
    s=re.sub(r'\.get(ChatVisibility|ChatWidth|ChatHeightFocused|ChatHeightUnfocused|ChatScale|ChatLineSpacing|BobView|SprintToggled|MaxFps|DistortionEffectScale)\(\).getValue\(\)',lambda m:'.'+m[1][0].lower()+m[1][1:],s)
    s=s.replace('return mc.options.getFov().getValue();','return (int)mc.options.fov;')
    s=re.sub(r'(?:MinecraftClient\.getInstance\(\)|mc|client)\.getCurrentFps\(\)','com.club.mixin.FpsAccess.club$fps()',s)
    if name.endswith('Screen'):
        s=s.replace('void close()','void onClose()').replace('super.close()', 'super.onClose()')
        s=re.sub(r'@Override public void render\(DrawContext (\w+), int mouseX, int mouseY, float delta\) \{',r'''@Override public void render(net.minecraft.client.util.math.MatrixStack matrices, int mouseX, int mouseY, float delta) {
        render(new DrawContext(matrices),mouseX,mouseY,delta);
    }
    public void render(DrawContext \1, int mouseX, int mouseY, float delta) {''',s)
        s=s.replace('void renderBackground(DrawContext ', 'void renderBackground(net.minecraft.client.util.math.MatrixStack ')
        s=s.replace('super.render(context,','super.render(context.getMatrices(),')
    if name=='HudManager':s=s.replace('HudRenderCallback.EVENT.register((ctx, tickCounter) -> {','HudRenderCallback.EVENT.register((matrices, tickCounter) -> {\n            var ctx=new com.club.compat.DrawContext(matrices);')
    if name=='ShulkerTooltipComponent':
        s=s.replace('import net.minecraft.client.gui.tooltip.TooltipComponent;','').replace(' implements TooltipComponent','').replace('@Override ','')
    if name=='MixinHitDepth':
        s=s.replace('BufferBuilder.BuiltBuffer','BufferBuilder').replace('BuiltBuffer buffer','BufferBuilder buffer').replace('drawWithGlobalProgram(Lnet/minecraft/client/render/BufferBuilder$BuiltBuffer;', 'draw(Lnet/minecraft/client/render/BufferBuilder;')
    if name=='OutlineBatch':
        s=s.replace('import net.minecraft.client.gl.SimpleFramebuffer;', '').replace('new SimpleFramebuffer(', 'new Framebuffer(').replace('if(buffer.isBatchEmpty())continue;', 'if(!buffer.isBuilding())continue;')
    if name in ('OutlineBatch','MixinHitLayer'):
        s=s.replace('com.mojang.blaze3d.systems.RenderSystem.getVertexSorting()', '0,0,0').replace('super("", null, null, 0,', 'super("", null, 0, 0,')
    if name=='MixinEntityRenderDispatcher':
        s=s.replace('private static void club$recolorHitbox', 'private void club$recolorHitbox').replace('pos.getPositionMatrix()', 'pos.getModel()').replace('pos.getNormalMatrix()', 'pos.getNormal()')
    if name=='MixinHeldItemRenderer':
        s=s.replace('json/ModelTransformationMode;', 'json/ModelTransformation$Mode;')
    if name=='MixinWorldRendererFrustum':
        s=s[:s.index('    @Shadow private Frustum frustum;')]+'''    @Inject(method="setupTerrain",at=@At("HEAD"))
    private void club$captureMainFrustum(net.minecraft.client.render.Camera camera,Frustum frustum,boolean forced,
                                         int frame,boolean spectator,CallbackInfo ci){
        if(!IrisCompat.inShadowPass())MainFrustum.set(frustum,camera.getPos());
    }
}
'''
    if name=='MixinGameRenderer':
        s=s.replace('MatrixStack;translate(FFF)V','MatrixStack;translate(DDD)V').replace('float club$totemLift(float y)','double club$totemLift(double y)').replace('SmallTotem.liftLegacyY(y)','SmallTotem.liftLegacyY((float)y)')
        s=s.replace('org.joml.Matrix4f','net.minecraft.util.math.Matrix4f').replace('original.scale(sx, 1f, 1f);','original.multiply(Matrix4f.scale(sx,1f,1f));').replace('tiltViewWhenHurt','bobViewWhenHurt')
    if name=='MixinInGameHud':
        s=s.replace('void club$flatItems(DrawContext context,','void club$flatItems(net.minecraft.client.util.math.MatrixStack matrices,').replace('FlatItems.render(context);','FlatItems.render(new DrawContext(matrices));')
        s=s[:s.index('    @Inject(method = "renderStatusBars"')]+'''    @Inject(method="renderStatusBars",at=@At("HEAD"))
    private void club$start(CallbackInfo ci){SaturationRender.beginFood();SaturationRender.beginHearts();}
    @Inject(method="renderStatusBars",at=@At(value="INVOKE",ordinal=3,
            target="Lnet/minecraft/client/gui/hud/InGameHud;drawTexture(Lnet/minecraft/client/util/math/MatrixStack;IIIIII)V"))
    private void club$heartIcon(CallbackInfo ci,@Local(index=26) int x,@Local(index=27) int y){if(ClubConfig.get().saturation)SaturationRender.heartIcon(x,y);}
    @ModifyArgs(method="renderStatusBars",at=@At(value="INVOKE",ordinal=10,
            target="Lnet/minecraft/client/gui/hud/InGameHud;drawTexture(Lnet/minecraft/client/util/math/MatrixStack;IIIIII)V"))
    private void club$foodIcon(Args args){if(ClubConfig.get().saturation)SaturationRender.foodIcon(args.get(1),args.get(2));}
    @Inject(method="renderStatusBars",at=@At("TAIL"))
    private void club$preview(net.minecraft.client.util.math.MatrixStack matrices, CallbackInfo ci){
        if(!ClubConfig.get().saturation)return;
        var player=net.minecraft.client.MinecraftClient.getInstance().player;
        if(player==null)return;
        var ctx=new DrawContext(matrices);
        SaturationRender.onRenderFood(ctx,player,0,0);
        SaturationRender.onRenderHealth(ctx,player,0,0,player.getMaxHealth(),(int)Math.ceil(player.getHealth()),10);
    }
}
'''
    if name=='UiShaders':
        # The fixed-function alpha test clips translucent edges even with a custom fragment shader.
        s=s.replace('boolean blend,cull,depth;', 'boolean blend,cull,depth,alphaTest;')
        s=s.replace('glEnable(GL_BLEND);glDisable(GL_CULL_FACE);','alphaTest=glIsEnabled(org.lwjgl.opengl.GL11.GL_ALPHA_TEST);\n        if(alphaTest)glDisable(org.lwjgl.opengl.GL11.GL_ALPHA_TEST);\n        glEnable(GL_BLEND);glDisable(GL_CULL_FACE);')
        s=s.replace('if(!blend)glDisable(GL_BLEND);','if(alphaTest)glEnable(org.lwjgl.opengl.GL11.GL_ALPHA_TEST);\n            if(!blend)glDisable(GL_BLEND);')
        s=s.replace('return MinecraftClient.getInstance().getTextureManager().getTexture(id).getGlId();','''var tm=MinecraftClient.getInstance().getTextureManager();
        if(tm.getTexture(id)==null)tm.bindTexture(id);
        return tm.getTexture(id).getGlId();''')
    return s


if __name__=='__main__':
    version,source,dest=sys.argv[1:4]
    folder=Path(source)
    if len(sys.argv)>4 and sys.argv[4]=='test':
        for path in folder.rglob("*.java"):
            if path.stem=='ShapePipeVertexTest':continue  # recorded renderer only
            out=Path(dest)/path.relative_to(folder)
            out.parent.mkdir(parents=True,exist_ok=True)
            s=path.read_text(encoding="utf-8")
            if version=='1.16.5':
                if path.stem=='HeartOverlayHookTest':
                    s=s.replace('for (AbstractInsnNode op : method(hud, "renderHealthBar").instructions) {','int ordinal=0; for (AbstractInsnNode op : method(hud, "renderStatusBars").instructions) {')
                    s=s.replace('!call.name.equals("drawHeart")','!call.name.equals("drawTexture") || ordinal++ != 3')
                    s=s.replace('var y = call.getPrevious().getPrevious().getPrevious().getPrevious();','var m=call.getPrevious(); while(m!=null && !(m instanceof VarInsnNode v && v.var==27))m=m.getPrevious(); var y=m;')
                    s=s.replace('assertEquals(20,','assertEquals(26,').replace('assertEquals(21,','assertEquals(27,')
                s=s.replace('import net.minecraft.client.gui.ScreenRect;', '')
                s=s.replace('class MtxScissorTest {','class MtxScissorTest { record ScreenRect(int getLeft,int getTop,int width,int height){}')
                s=re.sub(r'(?:com\.google\.gson\.)?JsonParser\.parse(?:String|Reader)\(', 'new com.google.gson.JsonParser().parse(',s)
                s=s.replace('en.keySet()', 'en.entrySet().stream().map(java.util.Map.Entry::getKey).toList()')
            if version in ('1.21.4','1.21.5') and path.stem=='MtxScissorTest':
                if version=='1.21.4':
                    s=s.replace('return given;','return given.transform(new org.joml.Matrix4f().scale(k,k,1));')
                    s=s.replace('float wantL = x * k, wantT = y * k, wantR = (x + w) * k, wantB = (y + h) * k;', 'float wantL=x,wantT=y,wantR=x+w,wantB=y+h;')
                else:s=s.replace('new org.joml.Matrix3x2f().scale(k, k)','new org.joml.Matrix4f().scale(k,k,1)')
            out.write_text(s,encoding="utf-8",newline="\n")
        sys.exit(0)
    if version=="1.16.5":
        for src in Path(__file__).with_name("legacy").rglob("*.java.in"):
            target=Path(dest)/"com/club"/src.relative_to(Path(__file__).with_name("legacy")).with_suffix("")
            target.parent.mkdir(parents=True,exist_ok=True)
            target.write_bytes(src.read_bytes())
        target=Path(dest)/"com/club/compat/DrawContext.java"
        target.parent.mkdir(parents=True,exist_ok=True)
        target.write_bytes(Path(__file__).with_name("DrawContext.java.in").read_bytes())
    for path in folder.rglob("*.java"):
        rel=path.relative_to(folder)
        if 'harness' in rel.parts or path.stem in ('ModernShapes','ShapePipe','DrawContextStateAccessor'):continue
        name=path.stem
        if version in ("1.21.4","1.21.5") and name in ('ModernBackend','ModernText','IconBatch','UiShaders','Ui','Backends','UiTexture','GlassBackdrop','TextPipe','IconPipe','PixelIcons','ClubPointer','MenuExamples','MenuOrnaments'):
            base=Path(__file__).resolve().parents[2]/'src/main/java'/rel
            path=base
        s=common(name,path.read_text(encoding="utf-8"))
        if version=='1.21': s=worldEvents(path.stem,s)
        if version in ("1.20.1","1.16.5"):
            if version=='1.16.5' and name in ('ShulkerTooltipData','MixinItemStackShulkerTooltip','MixinHitDamage','ExteriorStroke'):continue
            if name not in ('ModernBackend','ModernText','IconBatch','UiShaders','GlassBackdrop','UiTexture'):s=classic(path.stem,s)
        if version!='1.21':s=direct(name,s,version)
        if version in ('1.21.4','1.21.5'):s=newer(name,s,version)
        if version=='1.16.5':s=legacy(name,s)
        out=Path(dest)/rel
        out.parent.mkdir(parents=True,exist_ok=True)
        out.write_text(s,encoding="utf-8",newline="\n")
