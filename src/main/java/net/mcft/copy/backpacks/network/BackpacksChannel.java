package net.mcft.copy.backpacks.network;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import net.mcft.copy.backpacks.WearableBackpacks;

/** The mod's network channel and helpers for sending its two messages. */
public final class BackpacksChannel {

	private BackpacksChannel() {  }

	private static final String PROTOCOL = "1";

	public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
		new ResourceLocation(WearableBackpacks.MOD_ID, "main"),
		() -> PROTOCOL, PROTOCOL::equals, PROTOCOL::equals);

	/** Registers the messages. Called once during mod construction. */
	public static void register() {
		int id = 0;
		CHANNEL.messageBuilder(MessageBackpackUpdate.class, id++, NetworkDirection.PLAY_TO_CLIENT)
			.encoder(MessageBackpackUpdate::encode)
			.decoder(MessageBackpackUpdate::decode)
			.consumerMainThread(MessageBackpackUpdate::handle)
			.add();
		CHANNEL.messageBuilder(MessageOpenBackpack.class, id++, NetworkDirection.PLAY_TO_SERVER)
			.encoder(MessageOpenBackpack::encode)
			.decoder(MessageOpenBackpack::decode)
			.consumerMainThread(MessageOpenBackpack::handle)
			.add();
	}

	/** Sends a message to one player. */
	public static void sendTo(Object message, ServerPlayer player)
		{ CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), message); }

	/** Sends a message to everyone who can see the entity, and the entity itself if it's a player. */
	public static void sendToAllTracking(Object message, Entity entity) {
		if (entity.level().isClientSide) return;
		CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> entity), message);
	}

	/** Sends a message to the server. */
	public static void sendToServer(Object message)
		{ CHANNEL.sendToServer(message); }

}
