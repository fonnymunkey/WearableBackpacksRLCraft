package net.mcft.copy.backpacks.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;

import net.mcft.copy.backpacks.CommonEvents;

/** Every vanilla mob conversion (skeleton -> stray, husk -> zombie, zombie -> drowned, villager ->
 *  witch...) goes through Mob.convertTo, which builds the new mob and only copies its armor.
 *  Forge's LivingConversionEvent misses some of them (skeleton -> stray), so we hook convertTo itself. */
@Mixin(Mob.class)
public abstract class MobMixin {

	@Inject(method = "convertTo", at = @At("RETURN"))
	private <T extends Mob> void wearablebackpacks$moveBackpack(EntityType<T> type, boolean keepEquipment, CallbackInfoReturnable<T> cir) {
		// null when the conversion didn't happen (the old mob was already removed, or the type can't be created)
		T converted = cir.getReturnValue();
		if (converted != null) CommonEvents.moveBackpackOnConversion((Mob)(Object)this, converted);
	}

}
