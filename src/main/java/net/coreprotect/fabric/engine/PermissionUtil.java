package net.coreprotect.fabric.engine;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.permissions.Permissions;

import java.lang.reflect.Method;

public final class PermissionUtil {
	private static boolean checkedLucko = false;
	private static Method luckoCheckMethod = null;

	private PermissionUtil() {
	}

	public static boolean has(CommandSourceStack source, String node) {
		if (source == null) {
			return false;
		}
		if (source.getEntity() == null) {
			return true; // Console / command block
		}
		Boolean external = checkFabricPermissionsApi(source, node);
		if (external != null) {
			return external;
		}
		return source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER);
	}

	private static Boolean checkFabricPermissionsApi(CommandSourceStack source, String node) {
		if (!checkedLucko) {
			checkedLucko = true;
			try {
				Class<?> cls = Class.forName("me.lucko.fabric.api.permissions.v0.Permissions");
				luckoCheckMethod = cls.getMethod("check", CommandSourceStack.class, String.class, boolean.class);
			} catch (Throwable ignored) {
				luckoCheckMethod = null;
			}
		}
		if (luckoCheckMethod != null) {
			try {
				boolean defaultOp = source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER);
				Object res = luckoCheckMethod.invoke(null, source, node, defaultOp);
				if (res instanceof Boolean b) {
					return b;
				}
			} catch (Throwable ignored) {
			}
		}
		return null;
	}
}
