package net.mcft.copy.backpacks.network;

import java.util.function.Supplier;

import net.minecraft.client.Minecraft;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import net.mcft.copy.backpacks.api.BackpackHelper;
import net.mcft.copy.backpacks.misc.BackpackCapability;

/** Sends an equipped backpack's stack (so others can see it), or whether
 *  it's currently open (for the lid animation), to clients.
 *  Not used for backpacks in the Curios slot: Curios syncs those itself. */
public class MessageBackpackUpdate {

	private enum UpdateType { STACK, OPEN }

	private final int _entityId;
	private final UpdateType _type;
	private final ItemStack _stack;
	private final boolean _open;

	private MessageBackpackUpdate(int entityId, UpdateType type, ItemStack stack, boolean open) {
		_entityId = entityId;
		_type     = type;
		_stack    = stack;
		_open     = open;
	}

	public static MessageBackpackUpdate stack(Entity entity, ItemStack stack)
		{ return new MessageBackpackUpdate(entity.getId(), UpdateType.STACK, stack, false); }
	public static MessageBackpackUpdate open(Entity entity, boolean open)
		{ return new MessageBackpackUpdate(entity.getId(), UpdateType.OPEN, ItemStack.EMPTY, open); }

	public static void encode(MessageBackpackUpdate message, FriendlyByteBuf buffer) {
		buffer.writeVarInt(message._entityId);
		buffer.writeEnum(message._type);
		switch (message._type) {
			case STACK -> buffer.writeItem(message._stack);
			case OPEN -> buffer.writeBoolean(message._open);
		}
	}

	public static MessageBackpackUpdate decode(FriendlyByteBuf buffer) {
		int entityId = buffer.readVarInt();
		UpdateType type = buffer.readEnum(UpdateType.class);
		return switch (type) {
			case STACK -> new MessageBackpackUpdate(entityId, type, buffer.readItem(), false);
			case OPEN -> new MessageBackpackUpdate(entityId, type, ItemStack.EMPTY, buffer.readBoolean());
		};
	}

	public static void handle(MessageBackpackUpdate message, Supplier<NetworkEvent.Context> context) {
		DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientHandler.handle(message));
		context.get().setPacketHandled(true);
	}

	/** Kept in its own class so the server never loads client-only classes. */
	private static final class ClientHandler {
		static void handle(MessageBackpackUpdate message) {
			if (Minecraft.getInstance().level == null) return;
			Entity entity = Minecraft.getInstance().level.getEntity(message._entityId);
			if (!(BackpackHelper.getBackpackCapability(entity) instanceof BackpackCapability backpack)) return;
			switch (message._type) {
				case STACK -> backpack.stack = message._stack;
				case OPEN -> backpack.playersUsing = (message._open ? 1 : 0);
			}
		}
	}

}
