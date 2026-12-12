package com.tungsten.fcl.ui.multiplayer;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.util.Base64;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;

import androidx.core.content.FileProvider;

import com.tungsten.fcl.R;
import com.tungsten.fcl.activity.MainActivity;
import com.tungsten.fcl.game.FCLGameRepository;
import com.tungsten.fcl.setting.Profile;
import com.tungsten.fcl.setting.Profiles;
import com.tungsten.fcl.ui.UIManager;
import com.tungsten.fcl.ui.download.modpack.ModpackSelectionPage;
import com.tungsten.fclcore.game.Library;
import com.tungsten.fclcore.game.Version;
import com.tungsten.fcllibrary.component.ui.FCLPage;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Session parameters are one-shot; never change the user's saved server address. */
public final class PocoSession {
    private static String mode;
    private static String value;
    private static String pack;

    private PocoSession() {}

    public static synchronized void set(String m, String v, String p) {
        mode = m;
        value = v;
        pack = p;
    }

    public static synchronized void clear() {
        PocoLobby.clearVoiceLaunch();
        mode = null;
        value = null;
        pack = null;
    }

    public static synchronized String serverIp(String original) {
        if ("ip".equals(mode)) {
            return value;
        }
        return mode == null ? original : "";
    }

    public static synchronized void writeAndClear(Bundle bundle) {
        if (mode != null) {
            bundle.putString("POCO_SESSION_MODE", mode);
            bundle.putString("POCO_SESSION_VALUE", value);
            bundle.putString("POCO_SESSION_PACK", pack);
            if ("host".equals(mode)) PocoLobby.attachHost(bundle);
            PocoLobby.attachVoice(bundle);
        }
        clear();
    }

    static boolean enabled(Context context) {
        if (context.getSharedPreferences("third_party", Context.MODE_PRIVATE)
                .getBoolean("terracotta", false)) {
            return true;
        }
        new AlertDialog.Builder(context).setTitle("Ative o multijogador")
                .setMessage("Leia o aviso e ative o multijogador antes de criar ou entrar em uma sala por código.")
                .setPositiveButton("Abrir configurações", (d, w) -> {
                    UIManager manager = UIManager.getInstance();
                    manager.switchUI(manager.getMultiplayerUI());
                }).setNegativeButton("Cancelar", null).show();
        return false;
    }

    public static void host(Context context) {
        PocoLobby.create(context);
    }

    public static void legacyHost(Context context) {
        if (!enabled(context)) {
            return;
        }
        new AlertDialog.Builder(context).setTitle("Criar host")
                .setMessage("Inicie a versão selecionada, abra seu mundo e use Abrir para LAN. O launcher criará a sala e fornecerá um código. O mundo será executado no aparelho anfitrião.")
                .setPositiveButton("Jogar e criar host", (d, w) ->
                        MainActivity.getInstance().launchPocoSession("host", "", ""))
                .setNeutralButton("Exportar versão e mods", (d, w) -> exportPack(context))
                .setNegativeButton("Cancelar", null).show();
    }

    private static boolean validLink(String link) {
        if (link == null || link.length() > 2048) {
            return false;
        }
        try {
            URI uri = URI.create(link);
            return "https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null
                    && uri.getUserInfo() == null && uri.getFragment() == null;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static boolean validAddress(String address) {
        if (address == null || address.length() > 255) {
            return false;
        }
        return address.matches("[a-zA-Z0-9.-]+(:[0-9]{1,5})?")
                || address.matches("\\[[0-9a-fA-F:]+\\](:[0-9]{1,5})?");
    }

    public static void join(Context context, boolean ip) {
        if (!ip && context instanceof Activity a) { PocoLobby.joinCode(a); return; }
        joinLegacy(context, ip);
    }

    static void joinLegacy(Context context, boolean ip) {
        LinearLayout layout = new LinearLayout(context);
        layout.setOrientation(LinearLayout.VERTICAL);
        EditText address = new EditText(context);
        address.setSingleLine(true);
        address.setHint(ip ? "IP ou domínio:porta" : "Código de 5 números (convites antigos também aceitos)");
        layout.addView(address);
        EditText url = new EditText(context);
        url.setSingleLine(true);
        url.setHint("Link HTTPS do modpack (opcional)");
        layout.addView(url);
        new AlertDialog.Builder(context).setTitle(ip ? "Entrar por IP" : "Entrar por código")
                .setView(layout).setNegativeButton("Cancelar", null)
                .setPositiveButton("Continuar", (dialog, which) -> {
                    String code = address.getText().toString().trim();
                    String link = url.getText().toString().trim();
                    try {
                        if (!ip && code.startsWith("FC1:")) {
                            if (code.length() > 8192) {
                                throw new IllegalArgumentException();
                            }
                            JSONObject invite = new JSONObject(new String(Base64.decode(code.substring(4),
                                    Base64.URL_SAFE | Base64.NO_WRAP | Base64.NO_PADDING), StandardCharsets.UTF_8));
                            code = invite.getString("code");
                            link = invite.getString("pack");
                        }
                        if (code.isEmpty() || code.length() > 1024 || (ip && !validAddress(code))
                                || (!link.isEmpty() && !validLink(link))) {
                            throw new IllegalArgumentException();
                        }
                    } catch (Exception e) {
                        Toast.makeText(context, "Código, IP ou link inválido.", Toast.LENGTH_LONG).show();
                        return;
                    }
                    String selected = code;
                    String download = link;
                    if (!ip && selected.matches("[0-9]{5}")) {
                        PocoLobby.join(context, selected);
                        return;
                    }
                    if (!ip && selected.startsWith("FCH-")) {
                        PocoHostSync.lookup(context, selected, true, null);
                        return;
                    }
                    if (ip && download.isEmpty()) {
                        PocoHostSync.lookup(context, selected, false,
                                () -> MainActivity.getInstance().launchPocoSession("ip", selected, ""));
                        return;
                    }
                    if (!ip && !enabled(context)) {
                        return;
                    }
                    Runnable launch = () -> MainActivity.getInstance().launchPocoSession(
                            ip ? "ip" : "code", selected, download);
                    AlertDialog.Builder confirm = new AlertDialog.Builder(context)
                            .setTitle("Versão e mods do anfitrião")
                            .setMessage(download.isEmpty()
                                    ? "Use a mesma versão e os mesmos mods. Se recebeu um pacote, importe antes de entrar."
                                    : "O convite inclui um pacote de mods. Instale apenas se confiar no anfitrião. Confira a versão e os arquivos antes de jogar.")
                            .setPositiveButton("Entrar com versão atual", (d, w) -> launch.run())
                            .setNegativeButton("Cancelar", null);
                    confirm.setNeutralButton("Baixar / importar pacote", (d, w) -> {
                        copy(context, selected);
                        importPrompt(context, download);
                    });
                    confirm.show();
                }).show();
    }

    private static void copy(Context context, String text) {
        ClipboardManager manager = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
        manager.setPrimaryClip(ClipData.newPlainText("Fold Craft", text));
    }

    public static void shareInvite(Context context, String code) {
        EditText url = new EditText(context);
        url.setSingleLine(true);
        url.setHint("https://.../pacote.zip");
        new AlertDialog.Builder(context).setTitle("Convite com versão e mods")
                .setMessage("Use o endereço HTTPS do pacote exportado que você tem permissão para compartilhar. A publicação na nuvem ainda é separada.")
                .setView(url).setNegativeButton("Cancelar", null)
                .setPositiveButton("Copiar convite", (d, w) -> {
                    String link = url.getText().toString().trim();
                    if (!validLink(link)) {
                        Toast.makeText(context, "Link HTTPS inválido.", Toast.LENGTH_LONG).show();
                        return;
                    }
                    try {
                        JSONObject json = new JSONObject();
                        json.put("code", code);
                        json.put("pack", link);
                        copy(context, "FC1:" + Base64.encodeToString(json.toString().getBytes(StandardCharsets.UTF_8),
                                Base64.URL_SAFE | Base64.NO_WRAP | Base64.NO_PADDING));
                        Toast.makeText(context, "Convite com pacote copiado.", Toast.LENGTH_SHORT).show();
                    } catch (Exception e) {
                        Toast.makeText(context, "Não foi possível criar o convite.", Toast.LENGTH_LONG).show();
                    }
                }).show();
    }

    public static void guestPack(Context context, String link) {
        new AlertDialog.Builder(context).setTitle("Baixar versão e mods")
                .setMessage(validLink(link)
                        ? "Copie o link do pacote, volte ao launcher e escolha Baixar / importar pacote. Confira os mods antes de instalar."
                        : "Peça ao anfitrião o arquivo ZIP da versão e mods ou um convite FC1 com o link. Volte ao launcher para importar.")
                .setPositiveButton(validLink(link) ? "Copiar link" : "Entendi", (d, w) -> {
                    if (validLink(link)) {
                        copy(context, link);
                    }
                }).setNegativeButton("Voltar", null).show();
    }

    public static void importPrompt(Context context, String link) {
        UIManager manager = UIManager.getInstance();
        manager.switchUI(manager.getDownloadUI());
        ModpackSelectionPage page = new ModpackSelectionPage(context, FCLPage.PAGE_ID_TEMP,
                Profiles.getSelectedProfile(), null);
        manager.getDownloadUI().dismissCurrentTempPage();
        manager.getDownloadUI().showTempPage(page);
        if (validLink(link)) {
            page.downloadFromUrl(link);
        }
    }

    public static void exportPack(Context context) {
        Profile profile = Profiles.getSelectedProfile();
        String version = Profiles.getSelectedVersion();
        if (version == null) {
            Toast.makeText(context, "Selecione uma versão instalada.", Toast.LENGTH_LONG).show();
            return;
        }
        new AlertDialog.Builder(context).setTitle("Exportar versão e mods")
                .setMessage("Cria um ZIP da versão Forge e dos mods ativos, sem mundos, contas ou credenciais. Compartilhe somente mods cuja licença permite redistribuição.")
                .setPositiveButton("Exportar", (d, w) -> {
                    Toast.makeText(context, "Preparando pacote…", Toast.LENGTH_SHORT).show();
                    new Thread(() -> {
                        File target = null;
                        try {
                            FCLGameRepository repository = profile.getRepository();
                            Version resolved = repository.getVersion(version).resolve(repository);
                            String mc = repository.getGameVersion(version).orElseThrow(
                                    () -> new IllegalStateException("Versão do Minecraft não identificada"));
                            String forge = null;
                            for (Library library : resolved.getLibraries()) {
                                String name = library.getName();
                                if (name.startsWith("net.minecraftforge:forge:")) {
                                    String candidate = library.getVersion();
                                    if (candidate.startsWith(mc + "-")) {
                                        forge = candidate.substring(mc.length() + 1);
                                        break;
                                    }
                                }
                            }
                            if (forge == null || !forge.matches("[0-9]+(\\.[0-9]+)+")) {
                                throw new IllegalStateException("Versão Forge não identificada; exportação cancelada");
                            }
                            File mods = new File(repository.getRunDirectory(version), "mods");
                            File[] files = mods.listFiles(f -> f.isFile() && !Files.isSymbolicLink(f.toPath())
                                    && f.getName().toLowerCase(Locale.ROOT).endsWith(".jar"));
                            if (mods.exists() && files == null) {
                                throw new IllegalStateException("Não foi possível ler a pasta de mods");
                            }
                            if (files == null) {
                                files = new File[0];
                            }
                            Arrays.sort(files, Comparator.comparing(File::getName));
                            JSONObject loader = new JSONObject().put("id", "forge-" + forge).put("primary", true);
                            JSONObject game = new JSONObject().put("version", mc)
                                    .put("modLoaders", new JSONArray().put(loader));
                            JSONObject manifest = new JSONObject().put("manifestType", "minecraftModpack")
                                    .put("manifestVersion", 1).put("name", "Fold Craft - " + version)
                                    .put("version", "1.0").put("author", "Anfitrião")
                                    .put("minecraft", game).put("files", new JSONArray()).put("overrides", "overrides");
                            target = File.createTempFile("foldcraft-pack-", ".zip", context.getCacheDir());
                            try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(target))) {
                                zip.putNextEntry(new ZipEntry("manifest.json"));
                                zip.write(manifest.toString(2).getBytes(StandardCharsets.UTF_8));
                                zip.closeEntry();
                                byte[] buffer = new byte[65536];
                                for (File file : files) {
                                    zip.putNextEntry(new ZipEntry("overrides/mods/" + file.getName()));
                                    try (FileInputStream input = new FileInputStream(file)) {
                                        int read;
                                        while ((read = input.read(buffer)) != -1) {
                                            zip.write(buffer, 0, read);
                                        }
                                    }
                                    zip.closeEntry();
                                }
                            }
                            File result = target;
                            ((Activity) context).runOnUiThread(() -> {
                                if (((Activity) context).isFinishing()) {
                                    return;
                                }
                                Uri uri = FileProvider.getUriForFile(context,
                                        context.getString(R.string.file_browser_provider), result);
                                Intent send = new Intent(Intent.ACTION_SEND).setType("application/zip")
                                        .putExtra(Intent.EXTRA_STREAM, uri)
                                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                                send.setClipData(ClipData.newRawUri("Pacote Fold Craft", uri));
                                context.startActivity(Intent.createChooser(send, "Compartilhar pacote Forge"));
                            });
                        } catch (Exception e) {
                            if (target != null) {
                                target.delete();
                            }
                            ((Activity) context).runOnUiThread(() -> Toast.makeText(context,
                                    "Exportação cancelada: " + e.getMessage(), Toast.LENGTH_LONG).show());
                        }
                    }, "FoldCraftPackExport").start();
                }).setNegativeButton("Cancelar", null).show();
    }
}
