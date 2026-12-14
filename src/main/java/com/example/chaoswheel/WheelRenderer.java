package com.example.chaoswheel;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

/** Над блоком парит звезда, вокруг неё крутится кольцо предметов. Во время прокрутки всё раскручивается. */
public class WheelRenderer implements BlockEntityRenderer<WheelBlockEntity> {
    private final ItemRenderer itemRenderer;
    private final ItemStack star = new ItemStack(Items.NETHER_STAR);
    private final ItemStack[] ring = {
            new ItemStack(Items.TNT), new ItemStack(Items.GOLD_INGOT), new ItemStack(Items.DIAMOND),
            new ItemStack(Items.ANVIL), new ItemStack(Items.EMERALD), new ItemStack(Items.GOLDEN_APPLE)
    };

    public WheelRenderer(BlockEntityRendererProvider.Context ctx) {
        this.itemRenderer = ctx.getItemRenderer();
    }

    @Override
    public void render(WheelBlockEntity be, float partial, PoseStack ps, MultiBufferSource buf, int light, int overlay) {
        Level level = be.getLevel();
        if (level == null) return;

        float time = level.getGameTime() + partial;
        boolean spin = be.isSpinning();
        float speed = spin ? 28f : 2.5f;
        int full = LightTexture.FULL_BRIGHT;

        ps.pushPose();
        ps.translate(0.5, 1.5 + Math.sin(time * 0.1) * 0.06, 0.5);

        // звезда в центре
        ps.pushPose();
        ps.mulPose(Axis.YP.rotationDegrees(-time * speed * 0.6f));
        float starScale = spin ? 1.5f : 1.1f;
        ps.scale(starScale, starScale, starScale);
        itemRenderer.renderStatic(star, ItemDisplayContext.GROUND, full, OverlayTexture.NO_OVERLAY, ps, buf, level, 0);
        ps.popPose();

        // кольцо предметов
        ps.mulPose(Axis.YP.rotationDegrees(time * speed));
        for (int i = 0; i < ring.length; i++) {
            ps.pushPose();
            ps.mulPose(Axis.YP.rotationDegrees(i * 360f / ring.length));
            ps.translate(0.8, spin ? Math.sin(time * 0.5 + i) * 0.15 : 0, 0);
            ps.mulPose(Axis.YP.rotationDegrees(time * speed * 0.5f));
            ps.scale(0.55f, 0.55f, 0.55f);
            itemRenderer.renderStatic(ring[i], ItemDisplayContext.GROUND, full, OverlayTexture.NO_OVERLAY, ps, buf, level, 0);
            ps.popPose();
        }
        ps.popPose();
    }
}
