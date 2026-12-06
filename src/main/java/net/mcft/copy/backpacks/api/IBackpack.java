package net.mcft.copy.backpacks.api;

import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.capabilities.AutoRegisterCapability;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.CapabilityManager;
import net.minecraftforge.common.capabilities.CapabilityToken;

/** Interface which represents a "fully realized" backpack, consisting
 *  of a backpack stack, backpack data and some additional information
 *  such as the number of players using the backpack and animation info.
 *  <p>
 *  Entities that can wear backpacks get it as a capability; placed backpacks
 *  (the block entity) implement it directly. */
@AutoRegisterCapability
public interface IBackpack {

	/** The entity capability. Filled in by Forge once capabilities are registered. */
	Capability<IBackpack> CAPABILITY = CapabilityManager.get(new CapabilityToken<>(){});

	ItemStack getStack();
	void setStack(ItemStack value);

	IBackpackData getData();
	void setData(IBackpackData value);

	int getPlayersUsing();
	void setPlayersUsing(int value);

	int getLidTicks();
	int getPrevLidTicks();
	void setLidTicks(int value);

	default IBackpackType getBackpackType() {
		return BackpackHelper.getBackpackType(getStack());
	}

}
