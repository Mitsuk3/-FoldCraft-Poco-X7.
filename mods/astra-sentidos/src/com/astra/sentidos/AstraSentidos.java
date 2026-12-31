package com.astra.sentidos;

import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.Mod;

/**
 * Astra Sentidos: avisa o Astra Launcher sobre eventos do jogo para o celular vibrar.
 * Só faz algo no cliente e só quando o Astra passou a porta local da sessão; em outro launcher fica parado.
 */
@Mod("astrasentidos")
public final class AstraSentidos {
    public AstraSentidos() {
        if (!AstraLink.available()) return;
        try {
            Class.forName("net.minecraft.client.Minecraft", false, AstraSentidos.class.getClassLoader());
        } catch (Throwable notClient) {
            return;
        }
        MinecraftForge.EVENT_BUS.register(new ClientEvents());
    }
}
