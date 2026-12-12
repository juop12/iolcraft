package dev.julian.iolcraft.client.mixin;

import dev.julian.iolcraft.IolCraft;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.TitleScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Draws the "loaded" text on the main menu. */
@Mixin(TitleScreen.class)
public class TitleScreenMixin {
	@Inject(method = "extractRenderState", at = @At("TAIL"))
	private void iolcraft$drawLoaded(GuiGraphicsExtractor graphics, CallbackInfo ci) {
		graphics.text(Minecraft.getInstance().font, IolCraft.LOADED_TEXT, 4, 4, 0xFFFFFF55);
	}
}
