package com.lex0v0.piranport.network.payload;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.content.item.chart.SeaChartSettings;
import io.netty.buffer.ByteBuf;
import io.netty.handler.codec.DecoderException;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

// 0.3.4–0.6.4 服务端 -> 客户端海图雷达快照载荷：携带 128x128 零加载 2-bit 地形格（4096 字节：海洋/陆地/真实河流/深海）、
// 海上遗迹世界坐标，以及流式扫描阶段标志（完整 / 32x32 粗扫 / 高清待遗迹）。
public record SeaChartSyncPayload(
        String dimensionId,
        int centerX,
        int centerZ,
        int scaleBlocks,
        byte[] landBitmask,
        List<MarkerEntry> markers,
        byte stage
) implements CustomPacketPayload {
    public static final int GRID_SIZE = 128;
    public static final int CELL_BITS = 2;
    public static final int BITMASK_BYTES = (GRID_SIZE * GRID_SIZE * CELL_BITS) / 8; // 4096 bytes

    public static final byte CELL_OCEAN = 0;
    public static final byte CELL_LAND = 1;
    public static final byte CELL_RIVER = 2;
    public static final byte CELL_DEEP_OCEAN = 3;

    public static final byte STAGE_COMPLETE = 0;
    public static final byte STAGE_COARSE = 1;
    public static final byte STAGE_HD_SCANNING_MARKERS = 2;

    public SeaChartSyncPayload(
            String dimensionId,
            int centerX,
            int centerZ,
            int scaleBlocks,
            byte[] landBitmask,
            List<MarkerEntry> markers
    ) {
        this(dimensionId, centerX, centerZ, scaleBlocks, landBitmask, markers, STAGE_COMPLETE);
    }

    public boolean isCoarse() {
        return stage == STAGE_COARSE;
    }

    public boolean isScanning() {
        return stage != STAGE_COMPLETE;
    }

    public static final byte KIND_PORTAL_RUIN = 0;
    public static final byte KIND_SUPPLY_STATION = 1;
    public static final byte KIND_OUTPOST = 2;
    public static final byte KIND_ABYSSAL_BASE = 3;
    public static final byte KIND_SHIPWRECK = 4;
    public static final byte KIND_BURIED_TREASURE = 5;
    public static final byte KIND_OCEAN_MONUMENT = 6;
    public static final byte KIND_ACTIVE_PORTAL = 7;
    public static final byte KIND_CAMPAIGN_SITE = 8;
    public static final byte KIND_DECISIVE_MAIN_ISLAND = 9;
    public static final byte KIND_HARBOR = 10;
    public static final byte KIND_DECISIVE_SHINANO = 11;
    public static final byte KIND_DECISIVE_ERIKA = 12;
    public static final int MAX_MARKERS = 96;

    public static final CustomPacketPayload.Type<SeaChartSyncPayload> TYPE =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "sea_chart_sync"));

    public record MarkerEntry(byte kind, int worldX, int worldZ) {
        public static final StreamCodec<ByteBuf, MarkerEntry> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.BYTE, MarkerEntry::kind,
                ByteBufCodecs.VAR_INT, MarkerEntry::worldX,
                ByteBufCodecs.VAR_INT, MarkerEntry::worldZ,
                MarkerEntry::new
        );
    }

    public static final StreamCodec<ByteBuf, SeaChartSyncPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public SeaChartSyncPayload decode(ByteBuf buf) {
            String dim = ByteBufCodecs.stringUtf8(128).decode(buf);
            if (ResourceLocation.tryParse(dim) == null) {
                throw new DecoderException("Invalid sea chart dimension id: " + dim);
            }
            int cx = ByteBufCodecs.VAR_INT.decode(buf);
            int cz = ByteBufCodecs.VAR_INT.decode(buf);
            int scale = ByteBufCodecs.VAR_INT.decode(buf);
            if (scale != SeaChartSettings.SCALE_256
                    && scale != SeaChartSettings.SCALE_512
                    && scale != SeaChartSettings.SCALE_1024
                    && scale != SeaChartSettings.SCALE_2048) {
                throw new DecoderException("Invalid sea chart scale: " + scale);
            }
            byte[] mask = ByteBufCodecs.byteArray(BITMASK_BYTES).decode(buf);
            if (mask.length != BITMASK_BYTES) {
                throw new DecoderException("Invalid sea chart bitmask length: " + mask.length);
            }
            int count = ByteBufCodecs.VAR_INT.decode(buf);
            if (count < 0 || count > MAX_MARKERS) {
                throw new DecoderException("Invalid sea chart marker count: " + count);
            }
            List<MarkerEntry> list = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                MarkerEntry entry = MarkerEntry.STREAM_CODEC.decode(buf);
                if (entry.kind() < KIND_PORTAL_RUIN || entry.kind() > KIND_DECISIVE_ERIKA) {
                    throw new DecoderException("Invalid sea chart marker kind: " + entry.kind());
                }
                list.add(entry);
            }
            byte stage = ByteBufCodecs.BYTE.decode(buf);
            if (stage < STAGE_COMPLETE || stage > STAGE_HD_SCANNING_MARKERS) {
                throw new DecoderException("Invalid sea chart stage: " + stage);
            }
            return new SeaChartSyncPayload(dim, cx, cz, scale, mask, List.copyOf(list), stage);
        }

        @Override
        public void encode(ByteBuf buf, SeaChartSyncPayload payload) {
            ByteBufCodecs.stringUtf8(128).encode(buf, payload.dimensionId);
            ByteBufCodecs.VAR_INT.encode(buf, payload.centerX);
            ByteBufCodecs.VAR_INT.encode(buf, payload.centerZ);
            ByteBufCodecs.VAR_INT.encode(buf, payload.scaleBlocks);
            ByteBufCodecs.byteArray(BITMASK_BYTES).encode(buf, payload.landBitmask);
            ByteBufCodecs.VAR_INT.encode(buf, payload.markers.size());
            for (MarkerEntry entry : payload.markers) {
                MarkerEntry.STREAM_CODEC.encode(buf, entry);
            }
            ByteBufCodecs.BYTE.encode(buf, payload.stage);
        }
    };

    public static byte[] packTerrainCells(byte[] cells) {
        byte[] packed = new byte[BITMASK_BYTES];
        int total = Math.min(cells.length, GRID_SIZE * GRID_SIZE);
        for (int idx = 0; idx < total; idx++) {
            int val = cells[idx] & 3;
            if (val != 0) {
                packed[idx >> 2] |= (byte) (val << ((idx & 3) << 1));
            }
        }
        return packed;
    }

    public boolean isCellInBounds(int gx, int gz) {
        return gx >= 0 && gx < GRID_SIZE && gz >= 0 && gz < GRID_SIZE && landBitmask.length >= BITMASK_BYTES;
    }

    public byte cellAt(int gx, int gz) {
        if (!isCellInBounds(gx, gz)) {
            return CELL_OCEAN;
        }
        int idx = gz * GRID_SIZE + gx;
        return (byte) ((landBitmask[idx >> 2] >> ((idx & 3) << 1)) & 3);
    }

    public boolean isLandAtCell(int gx, int gz) {
        return cellAt(gx, gz) == CELL_LAND;
    }

    public boolean isRiverAtCell(int gx, int gz) {
        return cellAt(gx, gz) == CELL_RIVER;
    }

    public boolean isOceanAtCell(int gx, int gz) {
        byte cell = cellAt(gx, gz);
        return cell == CELL_OCEAN || cell == CELL_DEEP_OCEAN;
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
