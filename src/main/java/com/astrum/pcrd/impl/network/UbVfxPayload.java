package com.astrum.pcrd.impl.network;

import com.astrum.pcrd.impl.InternalIds;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.ApiStatus;

/**
 * Compact server-to-client cue for one accepted UB cast's multi-stage light VFX and optional side banner.
 *
 * <p>Replaces sending dozens of individual vanilla particle packets per victim on tick 0 with one bounded
 * message that lets nearby clients run a smooth 0.8s local choreography in world space while only the
 * caster's own client shows the slim side skill banner.
 */
@ApiStatus.Internal
public record UbVfxPayload(
        UUID casterId,
        ResourceLocation characterId,
        String ubName,
        String style,
        int primaryColor,
        int secondaryColor,
        boolean enhanced,
        int hits,
        double casterX,
        double casterY,
        double casterZ,
        float casterYaw,
        List<Target> targets) implements CustomPacketPayload {

    public static final Type<UbVfxPayload> TYPE = new Type<>(InternalIds.id("ub_vfx"));

    public static final int MAX_TARGETS = 24;
    public static final int MAX_NAME_LENGTH = 64;
    public static final int MAX_STYLE_LENGTH = 32;
    public static final int MAX_HITS = 8;

    public record Target(double x, double y, double z, float height) {
        public Target {
            x = Double.isFinite(x) ? x : 0.0;
            y = Double.isFinite(y) ? y : 0.0;
            z = Double.isFinite(z) ? z : 0.0;
            height = (Float.isFinite(height) && height > 0.1F) ? Math.min(height, 16.0F) : 1.8F;
        }

        public double chestY() {
            return y + height * 0.55;
        }
    }

    public static final StreamCodec<FriendlyByteBuf, UbVfxPayload> STREAM_CODEC =
            new StreamCodec<>() {
                @Override
                public UbVfxPayload decode(FriendlyByteBuf buf) {
                    UUID casterId = buf.readUUID();
                    ResourceLocation characterId = buf.readResourceLocation();
                    String ubName = buf.readUtf(MAX_NAME_LENGTH);
                    String style = buf.readUtf(MAX_STYLE_LENGTH);
                    int primaryColor = buf.readInt() & 0xFFFFFF;
                    int secondaryColor = buf.readInt() & 0xFFFFFF;
                    boolean enhanced = buf.readBoolean();
                    int hits = Math.max(1, Math.min(MAX_HITS, buf.readVarInt()));
                    double casterX = buf.readDouble();
                    double casterY = buf.readDouble();
                    double casterZ = buf.readDouble();
                    float casterYaw = buf.readFloat();
                    int count = Math.max(0, Math.min(MAX_TARGETS, buf.readVarInt()));
                    List<Target> targets = new ArrayList<>(count);
                    for (int i = 0; i < count; i++) {
                        double tx = buf.readDouble();
                        double ty = buf.readDouble();
                        double tz = buf.readDouble();
                        float th = buf.readFloat();
                        targets.add(new Target(tx, ty, tz, th));
                    }
                    return new UbVfxPayload(casterId, characterId, ubName, style,
                            primaryColor, secondaryColor, enhanced, hits,
                            casterX, casterY, casterZ, casterYaw, targets);
                }

                @Override
                public void encode(FriendlyByteBuf buf, UbVfxPayload payload) {
                    buf.writeUUID(payload.casterId());
                    buf.writeResourceLocation(payload.characterId());
                    buf.writeUtf(truncate(payload.ubName(), MAX_NAME_LENGTH), MAX_NAME_LENGTH);
                    buf.writeUtf(truncate(payload.style(), MAX_STYLE_LENGTH), MAX_STYLE_LENGTH);
                    buf.writeInt(payload.primaryColor() & 0xFFFFFF);
                    buf.writeInt(payload.secondaryColor() & 0xFFFFFF);
                    buf.writeBoolean(payload.enhanced());
                    buf.writeVarInt(Math.max(1, Math.min(MAX_HITS, payload.hits())));
                    buf.writeDouble(payload.casterX());
                    buf.writeDouble(payload.casterY());
                    buf.writeDouble(payload.casterZ());
                    buf.writeFloat(payload.casterYaw());
                    List<Target> list = payload.targets();
                    int count = Math.min(MAX_TARGETS, list.size());
                    buf.writeVarInt(count);
                    for (int i = 0; i < count; i++) {
                        Target t = list.get(i);
                        buf.writeDouble(t.x());
                        buf.writeDouble(t.y());
                        buf.writeDouble(t.z());
                        buf.writeFloat(t.height());
                    }
                }
            };

    public UbVfxPayload {
        ubName = ubName == null ? "" : truncate(ubName, MAX_NAME_LENGTH);
        style = (style == null || style.isBlank()) ? "slash_arc" : truncate(style, MAX_STYLE_LENGTH);
        primaryColor = primaryColor & 0xFFFFFF;
        secondaryColor = secondaryColor & 0xFFFFFF;
        hits = Math.max(1, Math.min(MAX_HITS, hits));
        casterX = Double.isFinite(casterX) ? casterX : 0.0;
        casterY = Double.isFinite(casterY) ? casterY : 0.0;
        casterZ = Double.isFinite(casterZ) ? casterZ : 0.0;
        casterYaw = Float.isFinite(casterYaw) ? casterYaw : 0.0F;
        if (targets == null) {
            targets = List.of();
        } else if (targets.size() > MAX_TARGETS) {
            targets = List.copyOf(targets.subList(0, MAX_TARGETS));
        } else {
            targets = List.copyOf(targets);
        }
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    private static String truncate(String s, int max) {
        if (s == null) {
            return "";
        }
        return s.length() <= max ? s : s.substring(0, max);
    }
}
