package com.amirab.grevive.mixin;

import com.amirab.grevive.GReviveHudRenderer;
import com.amirab.grevive.GReviveMod;
import net.minecraft.client.gui.hud.InGameHud;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(InGameHud.class)
public class InGameHudMixin {

    @Inject(method = "setOverlayMessage(Lnet/minecraft/text/Text;Z)V", at = @At("HEAD"))
    private void grevive$onOverlayMessage(Text message, boolean tinted, CallbackInfo ci) {
        if (GReviveHudRenderer.isInjectingFakeBar()) return;
        GReviveHudRenderer.recordServerHudText("OVERLAY", message);
        if (GReviveHudRenderer.looksLikeReviveBar(message)) {
            GReviveMod.onRealReviveBarDetected();
        }
    }

    @Inject(method = "setSubtitle(Lnet/minecraft/text/Text;)V", at = @At("HEAD"))
    private void grevive$onSubtitle(Text subtitle, CallbackInfo ci) {
        if (GReviveHudRenderer.isInjectingFakeBar()) return;
        GReviveHudRenderer.recordServerHudText("SUBTITLE", subtitle);
        if (GReviveHudRenderer.looksLikeReviveBar(subtitle)) {
            GReviveMod.onRealReviveBarDetected();
        }
    }
}
