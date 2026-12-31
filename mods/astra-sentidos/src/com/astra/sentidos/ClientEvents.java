package com.astra.sentidos;

import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/** Olha o jogador local a cada tick do cliente e transforma dano, golpe e mob atrás em vibração. */
public final class ClientEvents {
    private final GameAccess game = new GameAccess();
    private float lastHealth = -1;
    private int ticks;
    private long behindAt, telemetryAt;

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Object player = game.player();
        if (player == null) {
            lastHealth = -1;
            return;
        }
        float health = game.health(player);
        if (health >= 0) {
            if (lastHealth > 0 && health <= 0) AstraLink.haptic("death", lastHealth);
            else if (lastHealth > 0 && health < lastHealth - 0.01f) AstraLink.haptic("hurt", lastHealth - health);
            lastHealth = health;
        }
        if (++ticks % 10 == 0) {
            long now = System.currentTimeMillis();
            // Segunda tela: a cada meio segundo se alguém estiver olhando, senão só a cada 2 s para perguntar.
            if (now - telemetryAt >= (AstraLink.telemetryWanted() ? 450 : 2000)) {
                telemetryAt = now;
                String data = game.snapshot(player, health);
                if (data != null) AstraLink.telemetry(data);
            }
            if (now - behindAt > 4000 && game.monsterBehind(player)) {
                behindAt = now;
                AstraLink.haptic("behind", 0);
            }
        }
    }

    @SubscribeEvent
    public void onAttack(AttackEntityEvent event) {
        Object player = game.player();
        if (player != null && player == game.eventPlayer(event)) AstraLink.haptic("hit", 0);
    }
}
