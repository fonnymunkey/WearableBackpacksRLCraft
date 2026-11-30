package net.mcft.copy.backpacks.effect;

import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.entity.player.PlayerEvent;

import net.mcft.copy.backpacks.BackpacksContent;

/** "Encumbered": the default effect of wearing a backpack.
 *  <p>
 *  In 1.12.2 the backpack was usually set to RLMixins' Encumbered effect. That mod
 *  isn't on 1.20.1, so this is a new effect written for the port with the same numbers,
 *  per level: -5% movement speed, -10% mining speed, -15% attack speed, and 0.005
 *  exhaustion (hunger drain) every tick. */
public class EncumberedEffect extends MobEffect {

	// Fixed UUIDs so the modifiers replace themselves instead of stacking.
	private static final String MOVEMENT_SPEED_UUID = "5f2b7f4e-3c51-4d1e-9a0b-6a8f2e0c1b31";
	private static final String ATTACK_SPEED_UUID   = "8c1d0a52-7e2f-4b6a-b3d4-1f9e6c2a7d42";

	/** Mining speed lost per level (1.20.1 has no mining speed attribute, see onBreakSpeed). */
	public static final float DIG_SPEED_PER_LEVEL = 0.10F;
	/** Exhaustion added every tick per level. */
	public static final float EXHAUSTION_PER_LEVEL = 0.005F;

	public EncumberedEffect() {
		super(MobEffectCategory.HARMFUL, 0x785821);
		addAttributeModifier(Attributes.MOVEMENT_SPEED, MOVEMENT_SPEED_UUID, -0.05, AttributeModifier.Operation.MULTIPLY_TOTAL);
		addAttributeModifier(Attributes.ATTACK_SPEED, ATTACK_SPEED_UUID, -0.15, AttributeModifier.Operation.MULTIPLY_TOTAL);
	}

	/** Runs every tick. */
	@Override
	public boolean isDurationEffectTick(int duration, int amplifier) {
		return true;
	}

	@Override
	public void applyEffectTick(LivingEntity entity, int amplifier) {
		if (entity instanceof Player player) player.causeFoodExhaustion(EXHAUSTION_PER_LEVEL * (amplifier + 1));
	}

	/** Slows mining by 10% per level (works like a -10% multiply-total modifier would). */
	public static void onBreakSpeed(PlayerEvent.BreakSpeed event) {
		var instance = event.getEntity().getEffect(BackpacksContent.ENCUMBERED.get());
		if (instance == null) return;
		float multiplier = Math.max(0, 1 - DIG_SPEED_PER_LEVEL * (instance.getAmplifier() + 1));
		event.setNewSpeed(event.getNewSpeed() * multiplier);
	}

}
