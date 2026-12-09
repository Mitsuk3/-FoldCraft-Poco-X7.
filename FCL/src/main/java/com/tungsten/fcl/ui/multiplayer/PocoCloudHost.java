package com.tungsten.fcl.ui.multiplayer;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.text.InputType;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;

import javax.net.ssl.HttpsURLConnection;

/** Client for the separately hosted Rust controller. No resource provisioning or embedded secrets. */
public final class PocoCloudHost {
    private PocoCloudHost() {}

    public static void show(Context context) {
        LinearLayout form = new LinearLayout(context);
        form.setOrientation(LinearLayout.VERTICAL);
        EditText endpoint = new EditText(context);
        endpoint.setSingleLine(true);
        endpoint.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        endpoint.setHint("URL HTTPS do serviço Fold Craft");
        endpoint.setText(PocoHostSync.GATEWAY);
        form.addView(endpoint);
        EditText token = new EditText(context);
        token.setSingleLine(true);
        token.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        token.setHint("Chave do administrador do seu servidor");
        form.addView(token);
        new AlertDialog.Builder(context).setTitle("Host na nuvem")
                .setMessage("Gerencie um servidor Forge já instalado e configurado. Este botão não contrata hospedagem nem cria máquinas na nuvem.")
                .setView(form).setNegativeButton("Cancelar", null)
                .setPositiveButton("Conectar", (dialog, which) -> {
                    String url = endpoint.getText().toString().trim();
                    String secret = token.getText().toString();
                    token.setText("");
                    try {
                        URI origin = URI.create(url);
                        if (!"https".equalsIgnoreCase(origin.getScheme()) || origin.getHost() == null
                                || origin.getUserInfo() != null || origin.getQuery() != null
                                || origin.getFragment() != null
                                || (origin.getPath() != null && !origin.getPath().isEmpty()
                                && !"/".equals(origin.getPath())) || secret.length() < 32
                                || secret.length() > 512 || secret.indexOf('\n') >= 0
                                || secret.indexOf('\r') >= 0) {
                            throw new IllegalArgumentException();
                        }
                        menu(context, origin, secret);
                    } catch (IllegalArgumentException e) {
                        Toast.makeText(context, "Endereço HTTPS ou chave inválida.", Toast.LENGTH_LONG).show();
                    }
                }).show();
    }

    private static void menu(Context context, URI origin, String token) {
        String[] options = {"Consultar estado", "Iniciar servidor", "Desligar e salvar mundo"};
        new AlertDialog.Builder(context).setTitle("Servidor Forge na nuvem")
                .setItems(options, (dialog, which) -> {
                    if (which == 2) {
                        new AlertDialog.Builder(context).setTitle("Desligar servidor?")
                                .setMessage("Os jogadores serão desconectados. O Forge receberá o comando de encerramento.")
                                .setPositiveButton("Desligar", (d, w) -> request(context, origin, token, "stop"))
                                .setNegativeButton("Cancelar", null).show();
                    } else {
                        request(context, origin, token, which == 0 ? "status" : "start");
                    }
                }).setNegativeButton("Fechar", null).show();
    }

    private static void request(Context context, URI origin, String token, String operation) {
        Toast.makeText(context, "Consultando servidor…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            String message;
            String invite = "";
            HttpsURLConnection connection = null;
            try {
                connection = (HttpsURLConnection) origin.resolve("/v1/host/" + operation).toURL().openConnection();
                connection.setInstanceFollowRedirects(false);
                connection.setConnectTimeout(10000);
                connection.setReadTimeout(15000);
                connection.setRequestMethod("status".equals(operation) ? "GET" : "POST");
                connection.setRequestProperty("Authorization", "Bearer " + token);
                connection.setRequestProperty("Accept", "application/json");
                int status = connection.getResponseCode();
                if (status >= 200 && status < 300) {
                    try (InputStream input = connection.getInputStream();
                         ByteArrayOutputStream buffer = new ByteArrayOutputStream()) {
                        byte[] chunk = new byte[1024];
                        int n;
                        while ((n = input.read(chunk)) != -1) {
                            if (buffer.size() + n > 16384) {
                                throw new IllegalStateException("Resposta grande demais");
                            }
                            buffer.write(chunk, 0, n);
                        }
                        JSONObject json = new JSONObject(new String(buffer.toByteArray(), StandardCharsets.UTF_8));
                        String state = json.optString("state", "unknown");
                        invite = json.optString("invite", "");
                        if ("null".equals(invite)) invite = "";
                        message = switch (state) {
                            case "process_running" -> "Processo Java em execução. A prontidão do Minecraft ainda precisa ser conferida.";
                            case "offline" -> "Servidor desligado.";
                            case "stopping" -> "Servidor encerrando e salvando.";
                            default -> "Estado não reconhecido.";
                        };
                    }
                } else {
                    message = switch (status) {
                        case 401, 403 -> "Acesso não autorizado.";
                        case 409 -> "O servidor já está em execução.";
                        case 503 -> "Servidor de origem não configurado ou indisponível.";
                        default -> "Falha do serviço (HTTP " + status + ").";
                    };
                }
            } catch (Exception e) {
                message = "Não foi possível comunicar com o serviço HTTPS.";
            } finally {
                if (connection != null) {
                    connection.disconnect();
                }
            }
            String result = message;
            String roomInvite = invite;
            if (context instanceof Activity activity) {
                activity.runOnUiThread(() -> {
                    if (!activity.isFinishing() && !activity.isDestroyed()) {
                        AlertDialog.Builder dialog = new AlertDialog.Builder(context).setTitle("Estado do host")
                                .setMessage(roomInvite.isEmpty() ? result : result + "\n\nConvite da sala: " + roomInvite)
                                .setPositiveButton("Voltar", (d, w) -> menu(context, origin, token))
                                .setNegativeButton("Fechar", null);
                        if (!roomInvite.isEmpty()) {
                            dialog.setNeutralButton("Copiar convite", (d, w) -> {
                                android.content.ClipboardManager clipboard = (android.content.ClipboardManager)
                                        context.getSystemService(Context.CLIPBOARD_SERVICE);
                                clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Convite Fold Craft", roomInvite));
                            });
                        }
                        dialog.show();
                    }
                });
            }
        }, "FoldCraftCloudHost").start();
    }
}
