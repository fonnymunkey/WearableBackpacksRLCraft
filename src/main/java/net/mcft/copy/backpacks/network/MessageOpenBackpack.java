package net.mcft.copy.backpacks.network;

import java.util.function.Supplier;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import net.mcft.copy.backpacks.api.BackpackHelper;
import net.mcft.copy.backpacks.api.IBackpack;
import net.mcft.copy.backpacks.config.ModConfig;

/** Sent to the server when the client presses the "open backpack" key. */
public class MessageOpenBackpack {

	public MessageOpenBackpack() {  }

	public static void encode(MessageOpenBackpack message, FriendlyByteBuf buffer) {  }
	public static MessageOpenBackpack decode(FriendlyByteBuf buffer) { return new MessageOpenBackpack(); }

	public static void handle(MessageOpenBackpack message, Supplier<NetworkEvent.Context> context) {
		ServerPlayer player = context.get().getSender();
		context.get().setPacketHandled(true);
		if (player == null) return;
		// The server decides whether self interaction is allowed, not the client.
		IBackpack backpack = BackpackHelper.getBackpack(player);
		if ((backpack != null) && player.isAlive() && ModConfig.enableSelfInteraction())
			backpack.getBackpackType().onEquippedInteract(player, player, backpack);
	}

}
