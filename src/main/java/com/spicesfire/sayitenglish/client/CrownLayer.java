package com.spicesfire.sayitenglish.client;

import java.util.UUID;

import com.mojang.blaze3d.vertex.PoseStack;
import com.spicesfire.sayitenglish.SayIt;

import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Player;
//? if >=1.21.9 {
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
//?} else {
/*import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.EquipmentSlot;
*///?}
//? if >=1.21.11 {
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.rendertype.RenderTypes;
//?} else {
/*import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.renderer.RenderType;
*///?}

/**
 * The crown of the best speaker on the server: a small gold crown on the head. It sits on the hair when the
 * head is bare and grows a little and moves up when a helmet (or a pumpkin, a skull…) is worn, so it rests
 * on the helmet instead of cutting into it.
 */
//? if >=1.21.9 {
public class CrownLayer extends RenderLayer<AvatarRenderState, PlayerModel> {
//?} else {
/*public class CrownLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
*///?}
	private static final Identifier TEXTURE = SayIt.id("textures/entity/crown.png");
	/** Who wears it (from the server) and that player's entity id in this world (render states only carry the id). */
	public static volatile UUID wearer;
	private static volatile int wearerId = -1;
	private static ModelPart model;

	//? if >=1.21.9 {
	public CrownLayer(RenderLayerParent<AvatarRenderState, PlayerModel> parent) {
	//?} else {
	/*public CrownLayer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent) {
	*///?}
		super(parent);
	}

	/** Every client tick: the wearer's entity id in the current world. */
	public static void tick(Minecraft mc) {
		UUID w = wearer;
		Player p = w == null || mc.level == null ? null : mc.level.getPlayerByUUID(w);
		wearerId = p == null ? -1 : p.getId();
	}

	/**
	 * A ring of four gold walls 10 px wide (just outside the head and the hat layer) with three points per side and a
	 * gem on each face. Local y = 0 is the bottom of the band.
	 */
	private static ModelPart model() {
		if (model == null) {
			MeshDefinition mesh = new MeshDefinition();
			PartDefinition root = mesh.getRoot();
			root.addOrReplaceChild("band", CubeListBuilder.create()
					.texOffs(0, 0).addBox(-5, -2, -5, 10, 2, 1)
					.texOffs(0, 0).addBox(-5, -2, 4, 10, 2, 1)
					.texOffs(0, 3).addBox(-5, -2, -4, 1, 2, 8)
					.texOffs(0, 3).addBox(4, -2, -4, 1, 2, 8), PartPose.ZERO);
			CubeListBuilder points = CubeListBuilder.create();
			for (int x : new int[] {-5, -1, 3}) {
				points.texOffs(0, 14).addBox(x, -4, -5, 2, 2, 1);
				points.texOffs(0, 14).addBox(x, -4, 4, 2, 2, 1);
			}
			for (int x : new int[] {-5, 4}) {
				points.texOffs(8, 14).addBox(x, -4, -1, 1, 2, 2);
			}
			root.addOrReplaceChild("points", points, PartPose.ZERO);
			model = LayerDefinition.create(mesh, 32, 32).bakeRoot();
		}
		return model;
	}

	/** From the head's origin (the neck) to the crown's place: on the hair, or a bit higher and wider on a helmet. */
	private static void place(PoseStack pose, boolean helmet) {
		if (helmet) {
			// a helmet is 1 px thicker on every side and 1 px higher: the band goes around its top edge
			pose.translate(0, -8 / 16f, 0);
			pose.scale(1.16f, 1.1f, 1.16f);
		} else {
			pose.translate(0, -7 / 16f, 0);
		}
	}

	//? if >=1.21.9 {
	@Override
	public void submit(PoseStack pose, SubmitNodeCollector collector, int light, AvatarRenderState state, float yRot,
			float xRot) {
		if (state.id != wearerId || wearerId < 0 || state.isInvisible) {
			return;
		}
		pose.pushPose();
		getParentModel().getHead().translateAndRotate(pose);
		place(pose, !state.headEquipment.isEmpty());
		//? if >=1.21.11 {
		collector.submitModelPart(model(), pose, RenderTypes.entityCutout(TEXTURE), light, OverlayTexture.NO_OVERLAY, null);
		//?} else {
		/*collector.submitModelPart(model(), pose, RenderType.entityCutoutNoCull(TEXTURE), light, OverlayTexture.NO_OVERLAY, null);
		*///?}
		pose.popPose();
	}
	//?} else {
	/*@Override
	public void render(PoseStack pose, MultiBufferSource buffers, int light, AbstractClientPlayer player, float limbSwing,
			float limbSwingAmount, float partialTick, float ageInTicks, float netHeadYaw, float headPitch) {
		if (wearerId < 0 || player.getId() != wearerId || player.isInvisible()) {
			return;
		}
		pose.pushPose();
		getParentModel().getHead().translateAndRotate(pose);
		place(pose, !player.getItemBySlot(EquipmentSlot.HEAD).isEmpty());
		model().render(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE)), light, OverlayTexture.NO_OVERLAY);
		pose.popPose();
	}
	*///?}
}
