package dev.julian.iolcraft.client.mixin;

import dev.julian.iolcraft.IolCraft;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.Hud;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Draws the photo and the "loaded" text in the top-left corner of the in-game HUD. */
@Mixin(Hud.class)
public class HudMixin {
	private static final Identifier PHOTO = IolCraft.id("textures/gui/photo.png");
	private static final int SIZE = 48;
	private static final int MARGIN = 4;

	@Inject(method = "extractRenderState", at = @At("TAIL"))
	private void iolcraft$drawCorner(GuiGraphicsExtractor graphics, CallbackInfo ci) {
		// Draw the whole texture scaled into a SIZE x SIZE square.
		graphics.blit(GuiPipeline.TEXTURED, PHOTO, MARGIN, MARGIN, 0f, 0f, SIZE, SIZE, SIZE, SIZE);
		graphics.text(Minecraft.getInstance().font, IolCraft.LOADED_TEXT, MARGIN * 2 + SIZE, MARGIN, 0xFFFFFF55);
	}
}
