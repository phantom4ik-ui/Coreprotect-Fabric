package net.coreprotect.fabric.db;

import net.coreprotect.fabric.CoreProtectFabric;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagParser;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityProcessor;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.level.storage.ValueInput;

import java.util.Optional;

public final class SerializationUtil {
	private SerializationUtil() {
	}

	public static String blockId(BlockState state) {
		if (state == null) {
			return "minecraft:air";
		}
		Identifier key = BuiltInRegistries.BLOCK.getKey(state.getBlock());
		return key.toString();
	}

	public static String itemId(ItemStack stack) {
		if (stack == null || stack.isEmpty()) {
			return "minecraft:air";
		}
		Identifier key = BuiltInRegistries.ITEM.getKey(stack.getItem());
		return key.toString();
	}

	public static String entityId(Entity entity) {
		if (entity == null) {
			return "minecraft:unknown";
		}
		Identifier key = EntityType.getKey(entity.getType());
		return key.toString();
	}

	public static String serializeBlockState(BlockState state) {
		if (state == null) {
			return null;
		}
		try {
			return BlockState.CODEC.encodeStart(NbtOps.INSTANCE, state)
					.result()
					.map(Tag::toString)
					.orElse(null);
		} catch (Exception e) {
			CoreProtectFabric.LOGGER.debug("Failed to serialize BlockState {}", state, e);
			return null;
		}
	}

	public static BlockState deserializeBlockState(String snbt, String fallbackBlockId) {
		if (snbt != null && !snbt.isBlank()) {
			try {
				CompoundTag tag = TagParser.parseCompoundFully(snbt);
				Optional<BlockState> parsed = BlockState.CODEC.parse(NbtOps.INSTANCE, tag).result();
				if (parsed.isPresent()) {
					return parsed.get();
				}
			} catch (Exception e) {
				CoreProtectFabric.LOGGER.debug("Failed to deserialize BlockState SNBT {}", snbt, e);
			}
		}
		if (fallbackBlockId != null && !fallbackBlockId.isBlank()) {
			Identifier id = Identifier.tryParse(fallbackBlockId);
			if (id != null) {
				Block block = BuiltInRegistries.BLOCK.getValue(id);
				if (block != null) {
					return block.defaultBlockState();
				}
			}
		}
		return Blocks.AIR.defaultBlockState();
	}

	public static String serializeBlockEntity(BlockEntity blockEntity, HolderLookup.Provider registries) {
		if (blockEntity == null || registries == null) {
			return null;
		}
		try {
			CompoundTag tag = blockEntity.saveWithFullMetadata(registries);
			if (tag == null || tag.isEmpty()) {
				return null;
			}
			return tag.toString();
		} catch (Exception e) {
			CoreProtectFabric.LOGGER.debug("Failed to serialize BlockEntity at {}", blockEntity.getBlockPos(), e);
			return null;
		}
	}

	public static void applyBlockEntityNbt(ServerLevel level, BlockPos pos, String snbt) {
		if (snbt == null || snbt.isBlank()) {
			return;
		}
		BlockEntity be = level.getBlockEntity(pos);
		if (be == null) {
			return;
		}
		try {
			CompoundTag tag = TagParser.parseCompoundFully(snbt);
			tag.putInt("x", pos.getX());
			tag.putInt("y", pos.getY());
			tag.putInt("z", pos.getZ());
			ValueInput input = TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), tag);
			be.loadWithComponents(input);
			be.setChanged();
			level.sendBlockUpdated(pos, level.getBlockState(pos), level.getBlockState(pos), Block.UPDATE_ALL);
		} catch (Exception e) {
			CoreProtectFabric.LOGGER.debug("Failed to restore BlockEntity NBT at {}", pos, e);
		}
	}

	public static String serializeItemStack(ItemStack stack, HolderLookup.Provider registries) {
		if (stack == null || stack.isEmpty() || registries == null) {
			return null;
		}
		try {
			return ItemStack.CODEC.encodeStart(registries.createSerializationContext(NbtOps.INSTANCE), stack)
					.result()
					.map(Tag::toString)
					.orElse(null);
		} catch (Exception e) {
			CoreProtectFabric.LOGGER.debug("Failed to serialize ItemStack {}", stack, e);
			return null;
		}
	}

	public static ItemStack deserializeItemStack(String snbt, String fallbackItemId, int count, HolderLookup.Provider registries) {
		if (snbt != null && !snbt.isBlank() && registries != null) {
			try {
				CompoundTag tag = TagParser.parseCompoundFully(snbt);
				Optional<ItemStack> parsed = ItemStack.CODEC
						.parse(registries.createSerializationContext(NbtOps.INSTANCE), tag)
						.result();
				if (parsed.isPresent()) {
					ItemStack stack = parsed.get();
					if (count > 0) {
						stack.setCount(count);
					}
					return stack;
				}
			} catch (Exception e) {
				CoreProtectFabric.LOGGER.debug("Failed to deserialize ItemStack SNBT", e);
			}
		}
		if (fallbackItemId != null) {
			Identifier id = Identifier.tryParse(fallbackItemId);
			if (id != null) {
				return new ItemStack(BuiltInRegistries.ITEM.getValue(id), Math.max(1, count));
			}
		}
		return ItemStack.EMPTY;
	}

	public static String serializeEntity(Entity entity, HolderLookup.Provider registries) {
		if (entity == null || registries == null) {
			return null;
		}
		try {
			TagValueOutput output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, registries);
			if (entity.save(output)) {
				CompoundTag tag = output.buildResult();
				tag.remove("UUID");
				tag.remove("Health");
				tag.remove("DeathTime");
				tag.remove("HurtTime");
				tag.remove("HurtByTimestamp");
				return tag.toString();
			}
		} catch (Exception e) {
			CoreProtectFabric.LOGGER.debug("Failed to serialize Entity {}", entity, e);
		}
		return null;
	}

	public static boolean respawnEntity(ServerLevel level, BlockPos pos, String snbt, String fallbackEntityId) {
		try {
			if (snbt != null && !snbt.isBlank()) {
				CompoundTag tag = TagParser.parseCompoundFully(snbt);
				tag.remove("UUID");
				ValueInput input = TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), tag);
				Entity spawned = EntityType.loadEntityRecursive(input, level, EntitySpawnReason.COMMAND, entity -> {
					entity.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
					return entity;
				});
				if (spawned != null) {
					return level.addFreshEntity(spawned);
				}
			}
			if (fallbackEntityId != null) {
				Identifier id = Identifier.tryParse(fallbackEntityId);
				if (id != null) {
					EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getValue(id);
					Entity created = type.create(level, EntitySpawnReason.COMMAND);
					if (created != null) {
						created.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
						return level.addFreshEntity(created);
					}
				}
			}
		} catch (Exception e) {
			CoreProtectFabric.LOGGER.debug("Failed to respawn entity {} at {}", fallbackEntityId, pos, e);
		}
		return false;
	}
}
