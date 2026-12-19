package com.example.harfmodu;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

public class HarfModu implements ModInitializer {

	static final int BEKLE_HARF = 20 * 60;      // 60 sn sonra harf çıkar
	static final int HARF_SONRA_YOK = 20 * 10;  // 10 sn sonra yok olur
	static final int YOK_SURE = 20 * 5;         // 5 sn sonra geri gelir

	private final Random rnd = new Random();
	private int sayac = 0;
	private String harf = "a";

	private static class KayitliBlok {
		ServerLevel w; BlockPos pos; BlockState state; CompoundTag be;
	}
	private static class KayitliVarlik {
		ServerLevel w; CompoundTag nbt;
	}
	private final List<KayitliBlok> bloklar = new ArrayList<>();
	private final List<KayitliVarlik> varliklar = new ArrayList<>();

	@Override
	public void onInitialize() {
		ServerTickEvents.END_SERVER_TICK.register(this::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(s -> geriGetir());
	}

	private void tick(MinecraftServer server) {
		sayac++;

		if (sayac == BEKLE_HARF) {
			harf = String.valueOf((char) ('a' + rnd.nextInt(26)));
			for (ServerPlayer p : server.getPlayerList().getPlayers()) {
				p.connection.send(new ClientboundSetTitlesAnimationPacket(5, 60, 10));
				p.connection.send(new ClientboundSetSubtitleTextPacket(
						Component.literal("10 saniye sonra bu harfle başlamayan her şey yok olacak!")));
				p.connection.send(new ClientboundSetTitleTextPacket(
						Component.literal(harf.toUpperCase()).withStyle(ChatFormatting.BOLD, ChatFormatting.GOLD)));
			}
		}

		if (sayac == BEKLE_HARF + HARF_SONRA_YOK) {
			for (ServerPlayer p : server.getPlayerList().getPlayers()) {
				yokEt(p);
			}
		}

		if (sayac == BEKLE_HARF + HARF_SONRA_YOK + YOK_SURE) {
			geriGetir();
			sayac = 0;
		}
	}

	private void yokEt(ServerPlayer player) {
		ServerLevel world = player.serverLevel();
		ChunkPos cp = player.chunkPosition();
		int minX = (cp.x - 1) * 16, maxX = (cp.x + 1) * 16 + 15;
		int minZ = (cp.z - 1) * 16, maxZ = (cp.z + 1) * 16 + 15;
		int minY = world.getMinBuildHeight(), maxY = world.getMaxBuildHeight() - 1;

		// Canlılar (oyuncular hariç)
		AABB kutu = new AABB(minX, minY, minZ, maxX + 1, maxY + 1, maxZ + 1);
		for (LivingEntity e : world.getEntitiesOfClass(LivingEntity.class, kutu, x -> !(x instanceof Player))) {
			String ad = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath();
			if (ad.startsWith(harf)) continue;
			KayitliVarlik k = new KayitliVarlik();
			k.w = world;
			k.nbt = new CompoundTag();
			if (!e.save(k.nbt)) continue;
			varliklar.add(k);
			e.discard();
		}

		// Bloklar
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
		for (int x = minX; x <= maxX; x++) {
			for (int z = minZ; z <= maxZ; z++) {
				for (int y = minY; y <= maxY; y++) {
					m.set(x, y, z);
					BlockState st = world.getBlockState(m);
					if (st.isAir()) continue;
					String ad = BuiltInRegistries.BLOCK.getKey(st.getBlock()).getPath();
					if (ad.startsWith(harf)) continue;

					KayitliBlok k = new KayitliBlok();
					k.w = world;
					k.pos = m.immutable();
					k.state = st;
					BlockEntity be = world.getBlockEntity(m);
					if (be != null) {
						k.be = be.saveWithFullMetadata();
						world.removeBlockEntity(m); // içindekiler yere düşmesin
					}
					bloklar.add(k);
					world.setBlock(m, Blocks.AIR.defaultBlockState(), 2);
				}
			}
		}
	}

	private void geriGetir() {
		for (KayitliBlok k : bloklar) {
			k.w.setBlock(k.pos, k.state, 2);
			if (k.be != null) {
				BlockEntity be = k.w.getBlockEntity(k.pos);
				if (be != null) be.load(k.be);
			}
		}
		bloklar.clear();

		for (KayitliVarlik k : varliklar) {
			EntityType.create(k.nbt, k.w).ifPresent(k.w::addFreshEntity);
		}
		varliklar.clear();
	}
}
