package com.tungsten.fcl.ui.multiplayer;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;

final class AstraFriends {
    private AstraFriends() {}

    private static SharedPreferences prefs(Activity a) {
        return a.getSharedPreferences("astra_friends_local", Context.MODE_PRIVATE);
    }
    static boolean contains(Activity a, String nick) {
        return prefs(a).getStringSet("names", java.util.Collections.emptySet()).contains(nick);
    }
    static void toggle(Activity a, String nick) {
        if (!nick.matches("[A-Za-z0-9_]{1,16}")) return;
        HashSet<String> names = new HashSet<>(prefs(a).getStringSet("names", java.util.Collections.emptySet()));
        if (!names.remove(nick) && names.size() < 100) names.add(nick);
        prefs(a).edit().putStringSet("names", names).apply();
    }
    static void show(Activity a, Runnable copyInvite) {
        ArrayList<String> names = new ArrayList<>(prefs(a).getStringSet("names", java.util.Collections.emptySet()));
        names.sort(String.CASE_INSENSITIVE_ORDER);
        new AlertDialog.Builder(a).setTitle("Astra Friends — favoritos locais")
                .setMessage((names.isEmpty() ? "Nenhum favorito." : String.join("\n", names))
                        + "\n\nApelidos não comprovam identidade. Compartilhe o convite apenas com pessoas conhecidas.")
                .setNeutralButton("Copiar convite atual", (d,w) -> copyInvite.run())
                .setPositiveButton("Fechar", null)
                .setNegativeButton("Remover favorito", (d,w) -> {
                    if (!names.isEmpty()) new AlertDialog.Builder(a).setTitle("Remover favorito")
                            .setItems(names.toArray(new String[0]), (x,i) -> toggle(a, names.get(i))).show();
                }).show();
    }
}
