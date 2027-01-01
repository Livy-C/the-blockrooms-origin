package name.blockrooms.network;

import io.netty.buffer.ByteBuf;
import name.blockrooms.Blockrooms;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

public record NoclipCameraPayload(Identifier from, Identifier to) implements CustomPacketPayload {
    public static final Type<NoclipCameraPayload> TYPE = new Type<>(
            Identifier.fromNamespaceAndPath(Blockrooms.MODID, "noclip_camera"));
    public static final StreamCodec<ByteBuf, NoclipCameraPayload> STREAM_CODEC = StreamCodec.composite(
            Identifier.STREAM_CODEC, NoclipCameraPayload::from,
            Identifier.STREAM_CODEC, NoclipCameraPayload::to, NoclipCameraPayload::new);

    @Override
    public Type<NoclipCameraPayload> type() {
        return TYPE;
    }
}
