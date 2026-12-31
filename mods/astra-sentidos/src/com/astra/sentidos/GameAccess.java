package com.astra.sentidos;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * Acesso ao Minecraft por reflexão, com os nomes SRG que o Forge usa em tempo de execução (1.15/1.16).
 * Se algum nome não existir na versão, aquela parte só fica desligada.
 */
final class GameAccess {
    private boolean ready, broken;
    private Method getInstance, getHealth, posX, posY, posZ, allEntities, getPlayer;
    private Field playerField, worldField, yawField, fieldX, fieldY, fieldZ;
    private Class<?> monster, entity;

    private void init() {
        if (ready || broken) return;
        try {
            Class<?> mc = Class.forName("net.minecraft.client.Minecraft");
            getInstance = method(mc, "func_71410_x", "getInstance");
            playerField = field(mc, "field_71439_g", "player");
            worldField = field(mc, "field_71441_e", "world");
            Class<?> living = Class.forName("net.minecraft.entity.LivingEntity");
            getHealth = method(living, "func_110143_aJ", "getHealth");
            entity = Class.forName("net.minecraft.entity.Entity");
            yawField = field(entity, "field_70177_z", "rotationYaw");
            posX = method(entity, "func_226277_ct_", "getPosX");
            posY = method(entity, "func_226278_cu_", "getPosY");
            posZ = method(entity, "func_226281_cx_", "getPosZ");
            if (posX == null || posY == null || posZ == null) {
                fieldX = field(entity, "field_70165_t", "posX");
                fieldY = field(entity, "field_70163_u", "posY");
                fieldZ = field(entity, "field_70161_v", "posZ");
            }
            try {
                monster = Class.forName("net.minecraft.entity.monster.IMob");
            } catch (Throwable ignored) {
                monster = null;
            }
            if (getInstance == null || playerField == null || getHealth == null) broken = true;
            ready = true;
        } catch (Throwable t) {
            broken = true;
        }
    }

    Object player() {
        init();
        if (broken) return null;
        try {
            Object mc = getInstance.invoke(null);
            return mc == null ? null : playerField.get(mc);
        } catch (Throwable t) {
            return null;
        }
    }

    float health(Object player) {
        try {
            return ((Number) getHealth.invoke(player)).floatValue();
        } catch (Throwable t) {
            return -1;
        }
    }

    Object eventPlayer(Object event) {
        try {
            if (getPlayer == null) getPlayer = event.getClass().getMethod("getPlayer");
            return getPlayer.invoke(event);
        } catch (Throwable t) {
            return null;
        }
    }

    /** Um monstro a até 5 blocos, atrás do jogador (fora do campo de visão). */
    boolean monsterBehind(Object player) {
        if (monster == null || worldField == null || yawField == null) return false;
        try {
            Object world = worldField.get(getInstance.invoke(null));
            if (world == null) return false;
            Iterable<?> list = entities(world);
            if (list == null) return false;
            double px = x(player), py = y(player), pz = z(player);
            double yaw = Math.toRadians(((Number) yawField.get(player)).floatValue());
            double fx = -Math.sin(yaw), fz = Math.cos(yaw);
            int seen = 0;
            for (Object e : list) {
                if (++seen > 400) break;
                if (e == player || !monster.isInstance(e)) continue;
                double dx = x(e) - px, dy = y(e) - py, dz = z(e) - pz;
                double flat = Math.sqrt(dx * dx + dz * dz);
                if (flat < 0.5 || flat > 5 || Math.abs(dy) > 3) continue;
                if ((dx * fx + dz * fz) / flat < -0.35) return true;
            }
        } catch (Throwable t) {
            monster = null;
        }
        return false;
    }

    private Iterable<?> entities(Object world) throws Exception {
        if (allEntities == null) {
            allEntities = method(world.getClass(), "func_217416_b", "getAllEntities");
            if (allEntities == null) {
                for (Method m : world.getClass().getMethods()) {
                    if (m.getParameterCount() == 0 && Iterable.class.isAssignableFrom(m.getReturnType())
                            && !java.util.Collection.class.isAssignableFrom(m.getReturnType())) {
                        allEntities = m;
                        break;
                    }
                }
            }
            if (allEntities == null) {
                monster = null;
                return null;
            }
        }
        return (Iterable<?>) allEntities.invoke(world);
    }

    private double x(Object e) throws Exception {
        return posX != null ? ((Number) posX.invoke(e)).doubleValue() : fieldX.getDouble(e);
    }

    private double y(Object e) throws Exception {
        return posY != null ? ((Number) posY.invoke(e)).doubleValue() : fieldY.getDouble(e);
    }

    private double z(Object e) throws Exception {
        return posZ != null ? ((Number) posZ.invoke(e)).doubleValue() : fieldZ.getDouble(e);
    }

    private static Method method(Class<?> c, String... names) {
        for (Class<?> k = c; k != null; k = k.getSuperclass()) {
            for (String n : names) {
                try {
                    Method m = k.getDeclaredMethod(n);
                    m.setAccessible(true);
                    return m;
                } catch (Throwable ignored) {
                }
            }
        }
        return null;
    }

    private static Field field(Class<?> c, String... names) {
        for (Class<?> k = c; k != null; k = k.getSuperclass()) {
            for (String n : names) {
                try {
                    Field f = k.getDeclaredField(n);
                    f.setAccessible(true);
                    return f;
                } catch (Throwable ignored) {
                }
            }
        }
        return null;
    }
}
