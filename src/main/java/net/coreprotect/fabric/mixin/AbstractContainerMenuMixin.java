package net.coreprotect.fabric.mixin;

import net.coreprotect.fabric.db.SerializationUtil;
import net.coreprotect.fabric.hooks.LogRecorder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayList;
import java.util.List;

@Mixin(AbstractContainerMenu.class)
public class AbstractContainerMenuMixin {
	@Shadow
	@Final
	public NonNullList<Slot> slots;

	@Unique
	private record SlotSnapshot(int slotIndex, Container container, ItemStack stack) {
	}

	@Unique
	private static final ThreadLocal<List<SlotSnapshot>> coreprotect$preClickSnapshots = new ThreadLocal<>();

	@Inject(method = "clicked", at = @At("HEAD"))
	private void coreprotect$snapshotBeforeClick(int slotIndex, int button, ContainerInput input, Player player, CallbackInfo ci) {
		if (!(player instanceof ServerPlayer)) {
			return;
		}
		List<SlotSnapshot> snaps = new ArrayList<>();
		for (int i = 0; i < slots.size(); i++) {
			Slot s = slots.get(i);
			if (s != null && s.container != null && !(s.container instanceof Inventory)) {
				snaps.add(new SlotSnapshot(i, s.container, s.getItem().copy()));
			}
		}
		if (!snaps.isEmpty()) {
			coreprotect$preClickSnapshots.set(snaps);
		}
	}

	@Inject(method = "clicked", at = @At("RETURN"))
	private void coreprotect$diffAfterClick(int slotIndex, int button, ContainerInput input, Player player, CallbackInfo ci) {
		List<SlotSnapshot> beforeList = coreprotect$preClickSnapshots.get();
		coreprotect$preClickSnapshots.remove();
		if (beforeList == null || !(player instanceof ServerPlayer sp)) {
			return;
		}
		for (SlotSnapshot snap : beforeList) {
			if (snap.slotIndex >= slots.size()) {
				continue;
			}
			ItemStack before = snap.stack;
			ItemStack after = slots.get(snap.slotIndex).getItem();
			if (before.isEmpty() && after.isEmpty()) {
				continue;
			}
			BlockPos pos = LogRecorder.resolveContainerPos(snap.container);
			if (pos == null) {
				continue;
			}
			ServerLevel level = LogRecorder.resolveContainerLevel(snap.container);
			if (level == null) {
				level = sp.level();
			}
			String containerBlock = SerializationUtil.blockId(level.getBlockState(pos));
			String actor = sp.getGameProfile().name();
			String uuid = sp.getUUID().toString();

			if (ItemStack.isSameItemSameComponents(before, after)) {
				int delta = after.getCount() - before.getCount();
				if (delta > 0) {
					LogRecorder.logContainerTransaction(level, pos, actor, uuid, after, delta, true, containerBlock);
				} else if (delta < 0) {
					LogRecorder.logContainerTransaction(level, pos, actor, uuid, before, -delta, false, containerBlock);
				}
			} else {
				if (!before.isEmpty()) {
					LogRecorder.logContainerTransaction(level, pos, actor, uuid, before, before.getCount(), false, containerBlock);
				}
				if (!after.isEmpty()) {
					LogRecorder.logContainerTransaction(level, pos, actor, uuid, after, after.getCount(), true, containerBlock);
				}
			}
		}
	}
}
