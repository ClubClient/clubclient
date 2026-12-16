package com.club.modules.hitoutline;

//? if >=1.21.5 {
/*import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.DepthTestFunction;
import net.minecraft.client.gl.UniformType;
import net.minecraft.util.Identifier;

public final class HitPipelines {
    private HitPipelines() {}

    private static final RenderPipeline[] pipelines = new RenderPipeline[2];

    public static RenderPipeline depthTested(RenderPipeline original) {
        int i = original.isCull() ? 1 : 0;
        if (pipelines[i] == null) {
            pipelines[i] = RenderPipeline.builder()
                    .withLocation(Identifier.of("club", "pipeline/hit_outline_" + i))
                    .withVertexShader(original.getVertexShader())
                    .withFragmentShader(original.getFragmentShader())
                    .withSampler("Sampler0")
                    .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
                    .withUniform("Projection", UniformType.UNIFORM_BUFFER)
                    .withVertexFormat(original.getVertexFormat(), original.getVertexFormatMode())
                    .withCull(original.isCull())
                    .withDepthTestFunction(DepthTestFunction.LEQUAL_DEPTH_TEST)
                    // Allow for rounding between the model and mask without a slope-dependent offset.
                    .withDepthBias(0f, -2f)
                    .withDepthWrite(false)
                    .build();
        }
        return pipelines[i];
    }
}
*///?}
