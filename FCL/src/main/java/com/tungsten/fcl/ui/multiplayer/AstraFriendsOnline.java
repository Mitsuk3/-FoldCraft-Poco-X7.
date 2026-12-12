package com.tungsten.fcl.ui.multiplayer;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.widget.EditText;
import android.widget.Toast;
import org.json.JSONArray;
import org.json.JSONObject;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Locale;

/** Private, invitation-only contacts; online means panel activity in the last 90 seconds. */
final class AstraFriendsOnline {
    private AstraFriendsOnline() {}

    private static String secret(Activity a) {
        SharedPreferences prefs = a.getSharedPreferences("astra_friends_private", Context.MODE_PRIVATE);
        String value = prefs.getString("secret", "");
        if (value.matches("[0-9a-f]{48}")) return value;
        byte[] bytes = new byte[24];
        new SecureRandom().nextBytes(bytes);
        StringBuilder b = new StringBuilder();
        for (byte x : bytes) {
            b.append(String.format(Locale.ROOT, "%02x", x & 255));
        }
        String result = b.toString();
        if (!prefs.edit().putString("secret", result).commit()) throw new IllegalStateException("Não foi possível guardar a identidade local.");
        return result;
    }

    static void show(Activity a, String code, String member) {
        EditText nick = new EditText(a);
        nick.setSingleLine(true);
        nick.setHint("Apelido no Minecraft");
        nick.setText(a.getSharedPreferences("astra_friends_private", Context.MODE_PRIVATE).getString("nick", ""));
        new AlertDialog.Builder(a).setTitle("Friends Online — privado")
                .setMessage("Somente contatos aceitos por convite podem ver seu apelido e atividade recente. Use apenas com pessoas conhecidas. Sem busca pública ou mensagens.")
                .setView(nick).setNegativeButton("Cancelar", null)
                .setPositiveButton("Abrir", (d,w) -> {
                    String name = nick.getText().toString().trim();
                    if (!name.matches("[A-Za-z0-9_]{1,16}")) {
                        toast(a, "Apelido inválido.");
                        return;
                    }
                    a.getSharedPreferences("astra_friends_private", Context.MODE_PRIVATE).edit().putString("nick", name).apply();
                    try {
                        load(a, secret(a), name, code, member);
                    } catch (RuntimeException e) {
                        toast(a, "Não foi possível abrir Friends Online.");
                    }
                }).show();
    }

    /** Only an already opted-in private friends profile is queried. */
    static void fillPanel(Activity a, android.widget.LinearLayout panel, boolean host, String code, String member, java.util.function.Consumer<String> selectCode) {
        SharedPreferences prefs=a.getSharedPreferences("astra_friends_private",Context.MODE_PRIVATE);
        String key=prefs.getString("secret",""),name=prefs.getString("nick","");
        panel.removeAllViews();
        if(!key.matches("[0-9a-f]{48}")||!name.matches("[A-Za-z0-9_]{1,16}")){
            panel.addView(AstraLobby36.text(a,"Abra Amigos privados para ativar.",13,false));return;
        }
        panel.addView(AstraLobby36.text(a,"Consultando contatos privados…",13,false));
        PocoLobby.friendsRequest(a,"friends-state",body(key,"nick",name),result->{
            panel.removeAllViews();
            JSONArray list=result.optJSONArray(host?"contacts":"invitations");
            int count=0;
            if(list!=null)for(int i=0;i<list.length()&&count<20;i++){
                JSONObject item=list.optJSONObject(i);if(item==null)continue;
                String nick=item.optString("nick"),id=item.optString("id"),room=item.optString("code");
                if(!nick.matches("[A-Za-z0-9_]{1,16}")||!id.matches("[0-9a-f]{48}"))continue;
                if(host&&!item.optBoolean("online"))continue;
                if(!host&&!room.matches("[0-9]{5}"))continue;
                count++;
                AstraLobby36.add(a,panel,AstraLobby36.button(a,host?"●  "+nick+"  +":nick+"  •  "+room,false,()->{
                    if(host){
                        new AlertDialog.Builder(a).setMessage("Convidar "+nick+"? A entrada exige aprovação.")
                            .setNegativeButton("Cancelar",null).setPositiveButton("Enviar",(d,w)->PocoLobby.friendsRequest(a,"friends-invite",body(key,"id",id,"code",code,"member",member),v->toast(a,"Convite enviado."))).show();
                    }else if(selectCode!=null){selectCode.accept(room);}
                }));
            }
            if(count==0)panel.addView(AstraLobby36.text(a,host?"Nenhum amigo online recente.":"Nenhum convite privado.",13,false));
        });
    }

    private static void toast(Activity a, String text) {
        Toast.makeText(a, text, Toast.LENGTH_LONG).show();
    }

    private static JSONObject body(String key, Object... extras) {
        try {
            JSONObject b = new JSONObject().put("secret", key);
            for (int i = 0; i < extras.length; i += 2) {
                b.put((String) extras[i], extras[i + 1]);
            }
            return b;
        } catch (Exception e) {
            throw new IllegalArgumentException(e);
        }
    }

    private static void load(Activity a, String key, String name, String code, String member) {
        PocoLobby.friendsRequest(a, "friends-state", body(key, "nick", name), result -> {
            JSONArray contacts = result.optJSONArray("contacts");
            JSONArray invites = result.optJSONArray("invitations");
            ArrayList<String> labels = new ArrayList<>();
            ArrayList<Runnable> actions = new ArrayList<>();
            labels.add("Gerar convite privado (5 minutos)");
            actions.add(() -> PocoLobby.friendsRequest(a, "friends-code", body(key), r -> {
                String invite = r.optString("invite");
                if (!invite.matches("[0-9a-f]{48}")) return;
                new AlertDialog.Builder(a).setTitle("Convite de amizade")
                        .setMessage("Envie somente à pessoa que você conhece. O código é de uso único e expira em 5 minutos.")
                        .setPositiveButton("Copiar convite", (d,w) -> {
                            ClipboardManager cm = (ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE);
                            if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("Convite Astra Friends", invite));
                        }).setNegativeButton("Fechar", null).show();
            }));
            labels.add("Adicionar com convite privado");
            actions.add(() -> {
                EditText input = new EditText(a);
                input.setSingleLine(true);
                input.setHint("Código de amizade");
                new AlertDialog.Builder(a).setTitle("Aceitar amizade").setView(input)
                        .setMessage("Confirme somente convites recebidos de pessoas conhecidas.")
                        .setPositiveButton("Aceitar", (d,w) -> {
                            String invite = input.getText().toString().trim();
                            if (!invite.matches("[0-9a-f]{48}")) {
                                toast(a, "Convite inválido.");
                                return;
                            }
                            PocoLobby.friendsRequest(a, "friends-add", body(key, "invite", invite), r -> load(a,key,name,code,member));
                        }).setNegativeButton("Cancelar", null).show();
            });
            if (contacts != null) {
                for (int i = 0; i < contacts.length(); i++) {
                    JSONObject contact = contacts.optJSONObject(i);
                    if (contact == null) continue;
                    String id = contact.optString("id"), nick = contact.optString("nick");
                    boolean online = contact.optBoolean("online");
                    labels.add(nick + (online ? " — online recente" : " — offline"));
                    actions.add(() -> {
                        AlertDialog.Builder dialog = new AlertDialog.Builder(a).setTitle(nick)
                                .setMessage("Contato privado; apelido não comprova identidade.")
                                .setNegativeButton("Fechar", null)
                                .setNeutralButton("Remover", (d,w) -> new AlertDialog.Builder(a).setMessage("Remover amizade dos dois lados?")
                                        .setPositiveButton("Remover", (x,y) -> PocoLobby.friendsRequest(a,"friends-remove",body(key,"id",id),r -> load(a,key,name,code,member)))
                                        .setNegativeButton("Cancelar", null).show());
                        if (online && code.matches("[0-9]{5}") && member.matches("[0-9a-f]{48}")) {
                            dialog.setPositiveButton("Convidar para sala", (d,w) -> new AlertDialog.Builder(a).setMessage("Compartilhar o convite desta sala com " + nick + "? A entrada continua sujeita à aprovação.")
                                    .setPositiveButton("Enviar", (x,y) -> PocoLobby.friendsRequest(a,"friends-invite",body(key,"id",id,"code",code,"member",member),r -> toast(a,"Convite enviado.")))
                                    .setNegativeButton("Cancelar", null).show());
                        }
                        dialog.show();
                    });
                }
            }
            if (invites != null) {
                for (int i = 0; i < invites.length(); i++) {
                    JSONObject invite = invites.optJSONObject(i);
                    if (invite == null) continue;
                    String id = invite.optString("id"), room = invite.optString("code");
                    if (!room.matches("[0-9]{5}")) continue;
                    labels.add("Convite de sala: " + invite.optString("nick"));
                    actions.add(() -> new AlertDialog.Builder(a).setTitle("Convite privado")
                            .setMessage("Código: " + room + ". A entrada ainda depende da aprovação do anfitrião. Feche o jogo antes de entrar em outra sala.")
                            .setPositiveButton("Copiar código", (d,w) -> {
                                ClipboardManager cm = (ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE);
                                if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("Sala Astra", room));
                                PocoLobby.friendsRequest(a,"friends-dismiss",body(key,"id",id),r -> toast(a,"Código copiado."));
                            }).setNeutralButton("Recusar", (d,w) -> PocoLobby.friendsRequest(a,"friends-dismiss",body(key,"id",id),r -> load(a,key,name,code,member)))
                            .setNegativeButton("Fechar", null).show());
                }
            }
            new AlertDialog.Builder(a).setTitle("Friends Online — atividade recente")
                    .setItems(labels.toArray(new String[0]), (d,i) -> actions.get(i).run())
                    .setNeutralButton("Atualizar", (d,w) -> load(a,key,name,code,member))
                    .setNegativeButton("Fechar", null).show();
        });
    }
}
