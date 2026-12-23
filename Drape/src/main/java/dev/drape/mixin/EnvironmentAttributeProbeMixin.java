package dev.drape.mixin;

import dev.drape.core.Visuals;
import dev.drape.mc.DrapeClient;
import net.minecraft.world.attribute.EnvironmentAttribute;
import net.minecraft.world.attribute.EnvironmentAttributeProbe;
import net.minecraft.world.attribute.EnvironmentAttributes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Recolors the sky and fog the camera sees, keeping vanilla's day and night brightness. */
@Mixin(EnvironmentAttributeProbe.class)
public class EnvironmentAttributeProbeMixin {
    @Inject(method = "getValue", at = @At("RETURN"), cancellable = true)
    private void drape$tint(EnvironmentAttribute<?> attribute, float partialTick,
                            CallbackInfoReturnable<Object> cir) {
        int setting;
        if (attribute == EnvironmentAttributes.SKY_COLOR) setting = Visuals.SKY;
        else if (attribute == EnvironmentAttributes.FOG_COLOR) setting = Visuals.FOG;
        else return;
        if (DrapeClient.visuals == null || !DrapeClient.visuals.on(setting)) return;
        if (!(cir.getReturnValue() instanceof Integer original)) return;

        int brightest = Math.max((original >> 16) & 255, Math.max((original >> 8) & 255, original & 255));
        float light = Math.max(0.15f, brightest / 255f);
        int c = DrapeClient.visuals.tint(setting);
        int r = (int) (((c >> 16) & 255) * light);
        int g = (int) (((c >> 8) & 255) * light);
        int b = (int) ((c & 255) * light);
        cir.setReturnValue((original & 0xFF000000) | (r << 16) | (g << 8) | b);
    }
}
