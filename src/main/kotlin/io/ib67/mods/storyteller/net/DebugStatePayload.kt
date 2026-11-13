package io.ib67.mods.storyteller.net

import net.minecraft.network.RegistryFriendlyByteBuf
import net.minecraft.network.codec.StreamCodec
import net.minecraft.network.protocol.common.custom.CustomPacketPayload
import net.minecraft.resources.Identifier

data class DebugStatePayload(
    val enabled: Boolean,
) : CustomPacketPayload {

    override fun type(): CustomPacketPayload.Type<DebugStatePayload> = TYPE

    companion object {
        val TYPE: CustomPacketPayload.Type<DebugStatePayload> =
            CustomPacketPayload.Type(Identifier.fromNamespaceAndPath("storyteller", "debug_state"))

        val CODEC: StreamCodec<RegistryFriendlyByteBuf, DebugStatePayload> = StreamCodec.of(
            { buffer, payload -> buffer.writeBoolean(payload.enabled) },
            { buffer -> DebugStatePayload(buffer.readBoolean()) },
        )
    }
}
