package com.tungsten.fcl.ui.multiplayer;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.Context;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.widget.Toast;
import com.tungsten.fcl.activity.MainActivity;
import com.tungsten.fcl.game.FCLGameRepository;
import com.tungsten.fcl.setting.Profile;
import com.tungsten.fcl.setting.Profiles;
import com.tungsten.fcl.ui.UIManager;
import com.tungsten.fcl.ui.download.modpack.LocalModpackPage;
import com.tungsten.fclcore.game.Library;
import com.tungsten.fclcore.game.Version;
import com.tungsten.fcllibrary.component.ui.FCLPage;
import org.json.JSONObject;
import org.json.JSONArray;
import java.io.*;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.*;
import javax.net.ssl.HttpsURLConnection;

/** Cloud room preflight. No admin token, no arbitrary download URL, no automatic installation. */
public final class PocoHostSync {
    public static final String GATEWAY = "https://mitsuk3-foldcraft-host.mitsuk3-starling.workers.dev";
    private static final long MAX_PACK = 1024L * 1024 * 1024;
    private PocoHostSync() {}

    private static HttpsURLConnection request(String route, String invite) throws IOException {
        HttpsURLConnection c = (HttpsURLConnection) new URL(GATEWAY + route).openConnection();
        c.setConnectTimeout(10000);
        c.setReadTimeout(30000);
        c.setInstanceFollowRedirects(false);
        c.setRequestProperty("X-FoldCraft-Invite", invite);
        c.setRequestProperty("Accept-Encoding", "identity");
        return c;
    }

    private static String sha(byte[] bytes) {
        StringBuilder b = new StringBuilder(64);
        for (byte x : bytes) b.append(String.format(Locale.ROOT, "%02x", x & 255));
        return b.toString();
    }

    private static String digest(File file) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        try (InputStream in = new BufferedInputStream(new FileInputStream(file))) {
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) != -1) md.update(buf, 0, n);
        }
        return sha(md.digest());
    }

    private static JSONObject manifest(String invite) throws Exception {
        HttpsURLConnection c = request("/v1/sync/manifest", invite);
        try {
            int status = c.getResponseCode();
            if (status == 404) return null;
            if (status != 200) throw new IOException("Serviço de sincronização indisponível (HTTP " + status + ").");
            try (InputStream in = c.getInputStream(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                byte[] buf = new byte[4096];
                int n;
                while ((n = in.read(buf)) != -1) {
                    if (out.size() + n > 262144) throw new IOException("Manifesto muito grande.");
                    out.write(buf,0,n);
                }
                return new JSONObject(new String(out.toByteArray(), StandardCharsets.UTF_8));
            }
        } finally {
            c.disconnect(); }
    }

    private static Map<String,String> validate(JSONObject m) throws Exception {
        if (!"1.15.2".equals(m.getString("minecraft"))
                || !m.getString("forge").matches("31\\.[0-9]+\\.[0-9]+")
                || !m.getString("sha256").matches("[0-9a-f]{64}")
                || m.getLong("bytes") <= 0 || m.getLong("bytes") > MAX_PACK
                || !m.getString("address").matches("[A-Za-z0-9.\\-:\\[\\]]{1,255}"))
            throw new IOException("Manifesto incompatível.");
        JSONArray mods = m.getJSONArray("mods");
        if (mods.length() > 500) throw new IOException("Modpack grande demais.");
        Map<String,String> files = new TreeMap<>();
        for(int i=0;i<mods.length();i++){
            JSONObject item=mods.getJSONObject(i);
            String name=item.getString("name"), hash=item.getString("sha256");
            if(!name.matches("[A-Za-z0-9._ +()\\-]{1,200}") || !name.toLowerCase(Locale.ROOT).endsWith(".jar")
                    || !hash.matches("[0-9a-f]{64}") || item.getLong("bytes") < 0
                    || files.put(name,hash)!=null)
                throw new IOException("Lista de mods inválida.");
        }
        return files;
    }

    private static int compare(Profile profile, String id, JSONObject m, Map<String,String> remote) throws Exception {
        if (profile == null || id == null) return remote.size()+1;
        FCLGameRepository r=profile.getRepository();
        Version v=r.getVersion(id).resolve(r);
        String game=r.getGameVersion(id).orElse("");
        boolean loader=false;
        for(Library l:v.getLibraries()){
            if(l.getName().startsWith("net.minecraftforge:forge:")
                    && l.getVersion().equals(game+"-"+m.getString("forge"))) loader=true;
        }
        int differences=game.equals(m.getString("minecraft")) && loader ? 0:1;
        File dir=new File(r.getRunDirectory(id),"mods");
        File[] files=dir.listFiles(f->f.isFile() && f.getName().toLowerCase(Locale.ROOT).endsWith(".jar"));
        if(dir.exists()&&files==null)throw new IOException("Não foi possível ler os mods locais.");
        Map<String,String> local=new HashMap<>();
        if(files!=null)for(File f:files){
            if(Files.isSymbolicLink(f.toPath())) {
                differences++; continue; }
            local.put(f.getName(),digest(f));
        }
        for(Map.Entry<String,String> e:remote.entrySet())
            if(!e.getValue().equals(local.remove(e.getKey())))differences++;
        return differences+local.size();
    }

    public static void lookup(Context context, String invite, boolean requireCloud, Runnable fallback) {
        if (!(context instanceof Activity activity)) return;
        if(!invite.matches("[A-Za-z0-9.\\-:\\[\\]]{1,255}")) {
            Toast.makeText(context,"Código ou IP inválido.",Toast.LENGTH_LONG).show();return;
        }
        Profile profile=Profiles.getSelectedProfile();
        String id=Profiles.getSelectedVersion();
        ProgressDialog progress=new ProgressDialog(activity);
        progress.setMessage("Consultando versão e mods do anfitrião…");
        progress.setCancelable(false);progress.show();
        new Thread(()->{
            JSONObject result=null;int differences=-1;String error=null;
            try{
                result=manifest(invite);
                if(result!=null) differences=compare(profile,id,result,validate(result));
            }catch(Exception e){
                error=e.getMessage()==null?"Falha na sincronização.":e.getMessage();}
            JSONObject m=result;int count=differences;String failure=error;
            activity.runOnUiThread(()->{
                if(activity.isFinishing()||activity.isDestroyed())return;
                progress.dismiss();
                if(failure!=null||m==null){
                    AlertDialog.Builder dialog=new AlertDialog.Builder(activity).setTitle("Sincronização indisponível")
                        .setMessage(failure!=null?failure:"O anfitrião não publicou um pacote neste serviço.")
                        .setNegativeButton("Cancelar",null);
                    if(!requireCloud&&fallback!=null)dialog.setPositiveButton("Entrar sem sincronizar",(d,w)->fallback.run());
                    dialog.show();return;
                }
                String address=m.optString("address");
                if(count==0){
                    new AlertDialog.Builder(activity).setTitle("Versão e mods conferidos")
                        .setMessage("Minecraft "+m.optString("minecraft")+" / Forge "+m.optString("forge")+
                            "\nTodos os JARs ativos conferem por SHA-256.")
                        .setPositiveButton("Entrar",(d,w)->MainActivity.getInstance().launchPocoSession("ip",address,""))
                        .setNegativeButton("Cancelar",null).show();
                }else{
                    new AlertDialog.Builder(activity).setTitle("Sincronizar com o anfitrião")
                        .setMessage("Minecraft "+m.optString("minecraft")+" / Forge "+m.optString("forge")+
                            "\nDiferenças detectadas: "+count+"\nPacote: "+(m.optLong("bytes")/1048576)+" MiB"+
                            "\nBaixe somente de um anfitrião de confiança. A instalação será em uma instância separada; não apaga o seu mundo atual.")
                        .setPositiveButton("Baixar pacote",(d,w)->download(activity,profile,invite,m))
                        .setNegativeButton("Cancelar",null).show();
                }
            });
        },"PocoHostManifest").start();
    }

    private static void download(Activity activity,Profile profile,String invite,JSONObject m){
        if(profile==null){
            Toast.makeText(activity,"Selecione um perfil.",Toast.LENGTH_LONG).show();return;}
        ProgressDialog progress=new ProgressDialog(activity);
        progress.setMessage("Baixando e verificando pacote do anfitrião…");
        progress.setCancelable(false);progress.show();
        new Thread(()->{
            File target=null;String error=null;
            try{
                long expected=m.getLong("bytes");
                if(activity.getCacheDir().getUsableSpace()<expected+64L*1024*1024)throw new IOException("Espaço insuficiente.");
                target=File.createTempFile("foldcraft-sync-",".zip",activity.getCacheDir());
                HttpsURLConnection c=request("/v1/sync/package",invite);
                try{
                    if(c.getResponseCode()!=200)throw new IOException("Download indisponível.");
                    MessageDigest hash=MessageDigest.getInstance("SHA-256");
                    long total=0;
                    try(InputStream in=new BufferedInputStream(c.getInputStream());OutputStream out=new BufferedOutputStream(new FileOutputStream(target))){
                        byte[] buf=new byte[65536];int n;
                        while((n=in.read(buf))!=-1){
                            total+=n;if(total>expected)throw new IOException("Tamanho divergente.");
                            hash.update(buf,0,n);out.write(buf,0,n);
                        }
                    }
                    if(total!=expected||!sha(hash.digest()).equals(m.getString("sha256")))
                        throw new IOException("Pacote divergente do manifesto. Download descartado.");
                }finally{
                    c.disconnect();}
            }catch(Exception e){
                if(target!=null)target.delete();target=null;error=e.getMessage();}
            File file=target;String failure=error;
            activity.runOnUiThread(()->{
                if(activity.isFinishing()||activity.isDestroyed()){
                    if(file!=null)file.delete();return;}
                progress.dismiss();
                if(file==null){
                    new AlertDialog.Builder(activity).setTitle("Download não concluído").setMessage(failure).setPositiveButton("OK",null).show();return;}
                ClipboardManager clipboard=(ClipboardManager)activity.getSystemService(Context.CLIPBOARD_SERVICE);
                clipboard.setPrimaryClip(ClipData.newPlainText("Convite Fold Craft",invite));
                UIManager manager=UIManager.getInstance();
                manager.switchUI(manager.getDownloadUI());
                manager.getDownloadUI().dismissCurrentTempPage();
                manager.getDownloadUI().showTempPage(new LocalModpackPage(activity,FCLPage.PAGE_ID_TEMP,profile,null,file));
                Toast.makeText(activity,"Pacote verificado. Confirme a instalação, selecione a nova versão e entre novamente pelo convite copiado.",Toast.LENGTH_LONG).show();
            });
        },"PocoHostDownload").start();
    }
}
