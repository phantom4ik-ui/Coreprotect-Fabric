package net.coreprotect.fabric.model;

import net.minecraft.core.BlockPos;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

public class QueryFilter {
	private final List<String> includeUsers = new ArrayList<>();
	private final List<String> excludeUsers = new ArrayList<>();
	private final Set<ActionType> includeActions = EnumSet.noneOf(ActionType.class);
	private final Set<ActionType> excludeActions = EnumSet.noneOf(ActionType.class);
	private final List<String> includeTargets = new ArrayList<>();
	private final List<String> excludeTargets = new ArrayList<>();

	private Long minTimeEpoch;
	private Long maxTimeEpoch;
	private Integer radius;
	private boolean globalRadius;
	private BlockPos origin;
	private BlockPos exactPos;
	private String world;
	private Boolean rolledBackOnly;

	private boolean preview;
	private boolean countOnly;
	private boolean silent;
	private boolean verbose;

	private int page = 1;
	private int pageSize = 7;

	public List<String> getIncludeUsers() {
		return includeUsers;
	}

	public List<String> getExcludeUsers() {
		return excludeUsers;
	}

	public Set<ActionType> getIncludeActions() {
		return includeActions;
	}

	public Set<ActionType> getExcludeActions() {
		return excludeActions;
	}

	public List<String> getIncludeTargets() {
		return includeTargets;
	}

	public List<String> getExcludeTargets() {
		return excludeTargets;
	}

	public Long getMinTimeEpoch() {
		return minTimeEpoch;
	}

	public void setMinTimeEpoch(Long minTimeEpoch) {
		this.minTimeEpoch = minTimeEpoch;
	}

	public Long getMaxTimeEpoch() {
		return maxTimeEpoch;
	}

	public void setMaxTimeEpoch(Long maxTimeEpoch) {
		this.maxTimeEpoch = maxTimeEpoch;
	}

	public Integer getRadius() {
		return radius;
	}

	public void setRadius(Integer radius) {
		this.radius = radius;
	}

	public boolean isGlobalRadius() {
		return globalRadius;
	}

	public void setGlobalRadius(boolean globalRadius) {
		this.globalRadius = globalRadius;
	}

	public BlockPos getOrigin() {
		return origin;
	}

	public void setOrigin(BlockPos origin) {
		this.origin = origin;
	}

	public BlockPos getExactPos() {
		return exactPos;
	}

	public void setExactPos(BlockPos exactPos) {
		this.exactPos = exactPos;
	}

	public String getWorld() {
		return world;
	}

	public void setWorld(String world) {
		this.world = world;
	}

	public Boolean getRolledBackOnly() {
		return rolledBackOnly;
	}

	public void setRolledBackOnly(Boolean rolledBackOnly) {
		this.rolledBackOnly = rolledBackOnly;
	}

	public boolean isPreview() {
		return preview;
	}

	public void setPreview(boolean preview) {
		this.preview = preview;
	}

	public boolean isCountOnly() {
		return countOnly;
	}

	public void setCountOnly(boolean countOnly) {
		this.countOnly = countOnly;
	}

	public boolean isSilent() {
		return silent;
	}

	public void setSilent(boolean silent) {
		this.silent = silent;
	}

	public boolean isVerbose() {
		return verbose;
	}

	public void setVerbose(boolean verbose) {
		this.verbose = verbose;
	}

	public int getPage() {
		return page;
	}

	public void setPage(int page) {
		this.page = Math.max(1, page);
	}

	public int getPageSize() {
		return pageSize;
	}

	public void setPageSize(int pageSize) {
		this.pageSize = Math.max(1, Math.min(50, pageSize));
	}

	public QueryFilter copyWithPage(int newPage, int newPageSize) {
		QueryFilter copy = new QueryFilter();
		copy.includeUsers.addAll(this.includeUsers);
		copy.excludeUsers.addAll(this.excludeUsers);
		copy.includeActions.addAll(this.includeActions);
		copy.excludeActions.addAll(this.excludeActions);
		copy.includeTargets.addAll(this.includeTargets);
		copy.excludeTargets.addAll(this.excludeTargets);
		copy.minTimeEpoch = this.minTimeEpoch;
		copy.maxTimeEpoch = this.maxTimeEpoch;
		copy.radius = this.radius;
		copy.globalRadius = this.globalRadius;
		copy.origin = this.origin;
		copy.exactPos = this.exactPos;
		copy.world = this.world;
		copy.rolledBackOnly = this.rolledBackOnly;
		copy.preview = this.preview;
		copy.countOnly = this.countOnly;
		copy.silent = this.silent;
		copy.verbose = this.verbose;
		copy.page = Math.max(1, newPage);
		copy.pageSize = Math.max(1, Math.min(50, newPageSize));
		return copy;
	}
}
