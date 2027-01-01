package dev.playerfinder.mixin;

import dev.playerfinder.PlayerFinder;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Entity.class)
public class EntityMixin {
    @Inject(method = "getTeamColorValue", at = @At("HEAD"), cancellable = true)
    private void playerfinder$colour(CallbackInfoReturnable<Integer> cir) {
        Entity self = (Entity) (Object) this;
        if (PlayerFinder.shouldGlow(self)) {
            cir.setReturnValue(PlayerFinder.colourFor(self.getName().getString()));
        }
    }
}
