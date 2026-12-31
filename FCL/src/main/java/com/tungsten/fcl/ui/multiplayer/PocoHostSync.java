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
import com.tungsten.fcl.game.ModpackHelper;
import com.tungsten.fclcore.mod.Modpack;
import com.tungsten.fcl.ui.TaskDialog;
import com.tungsten.fcl.util.TaskCancellationAction;
import com.tungsten.fclcore.task.Task;
import com.tungsten.fclcore.task.TaskExecutor;
import com.tungsten.fclcore.task.TaskListener;
import androidx.appcompat.app.AppCompatDialog;
import java.util.zip.ZipFile;
import java.util.zip.ZipEntry;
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

/** Cloud room preflight with consent, exact archive verification and isolated installation. */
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

    static String sha(byte[] bytes) {
        StringBuilder b = new StringBuilder(64);
        for (byte x : bytes) b.append(String.format(Locale.ROOT, "%02x", x & 255));
        return b.toString();
    }

    static String digest(File file) throws Exception {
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
            c.disconnect(); 
            }
    }

    static Map<String,String> validate(JSONObject m) throws Exception {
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

    static int compare(Profile profile, String id, JSONObject m, Map<String,String> remote) throws Exception {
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
        File[] files=dir.listFiles(f->f.isFile() && f.getName().toLowerCase(Locale.ROOT).endsWith(".jar") && !AstraOwnMods.own(f.getName()));
        if(dir.exists()&&files==null)throw new IOException("Não foi possível ler os mods locais.");
        Map<String,String> local=new HashMap<>();
        if(files!=null)for(File f:files){
            if(Files.isSymbolicLink(f.toPath())) {
                differences++; continue; 
                }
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
            JSONObject result=null;int differences=-1;String error=null;String matching=null;
            try{
                result=manifest(invite);
                if(result!=null) {
                    Map<String,String> required=validate(result);
                    differences=compare(profile,id,result,required);
                    if(differences==0) matching=id;
                    else if(profile!=null) {
                        for(Version v:profile.getRepository().getVersions()) {
                            if(v.isHidden()||v.getId().equals(id)) continue;
                            try {
                                if(compare(profile,v.getId(),result,required)==0) {
                                    matching=v.getId();break;
                                }
                            }catch(Exception ignored){}
                        }
                    }
                }
            }catch(Exception e){
                error=e.getMessage()==null?"Falha na sincronização.":e.getMessage();
                }
            JSONObject m=result;int count=differences;String failure=error;String compatible=matching;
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
                if(compatible!=null){
                    new AlertDialog.Builder(activity).setTitle("Versão e mods conferidos")
                        .setMessage("Minecraft "+m.optString("minecraft")+" / Forge "+m.optString("forge")+
                            "\nInstalação compatível: "+compatible+"\nNenhum download de mods necessário.")
                        .setPositiveButton("Entrar",(d,w)->joinVerified(activity,profile,compatible,address))
                        .setNegativeButton("Cancelar",null).show();
                }else{
                    new AlertDialog.Builder(activity).setTitle("Sincronizar com o anfitrião")
                        .setMessage("Minecraft "+m.optString("minecraft")+" / Forge "+m.optString("forge")+
                            "\nDiferenças detectadas: "+count+"\nPacote: "+(m.optLong("bytes")/1048576)+" MiB"+
                            "\nBaixe somente de um anfitrião de confiança. A instalação será em uma instância separada; não apaga o seu mundo atual.")
                        .setPositiveButton("Baixar, instalar e entrar",(d,w)->download(activity,profile,invite,m))
                        .setNegativeButton("Cancelar",null).show();
                }
            });
        },"PocoHostManifest").start();
    }

    private static void download(Activity activity,Profile profile,String invite,JSONObject m){
        if(profile==null){
            Toast.makeText(activity,"Selecione um perfil.",Toast.LENGTH_LONG).show();return;
            }
        ProgressDialog progress=new ProgressDialog(activity);
        progress.setMessage("Baixando e verificando pacote do anfitrião…");
        progress.setCancelable(false);progress.show();
        new Thread(()->{
            File target=null;String error=null;Modpack parsed=null;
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
                    c.disconnect();
                    }
                validateArchive(target,m);
                parsed=ModpackHelper.readModpackManifest(target.toPath(),StandardCharsets.UTF_8);
            }catch(Exception e){
                if(target!=null)target.delete();target=null;error=e.getMessage();
                }
            File file=target;String failure=error;Modpack pack=parsed;
            activity.runOnUiThread(()->{
                if(activity.isFinishing()||activity.isDestroyed()){
                    if(file!=null)file.delete();return;
                    }
                progress.dismiss();
                if(file==null){
                    new AlertDialog.Builder(activity).setTitle("Download não concluído").setMessage(failure).setPositiveButton("OK",null).show();return;
                    }
                installAndJoin(activity,profile,file,pack,m);
            });
        },"PocoHostDownload").start();
    }

    private static void joinVerified(Activity activity,Profile profile,String id,String address) {
        if(activity.isFinishing()||activity.isDestroyed())return;
        if(profile==null||Profiles.getSelectedProfile()!=profile||!profile.getRepository().hasVersion(id)){
            Toast.makeText(activity,"O perfil mudou. Entre novamente pelo código.",Toast.LENGTH_LONG).show();return;
        }
        profile.setSelectedVersion(id);
        MainActivity.getInstance().launchPocoSession("ip",address,"");
    }

    /** Strict pack format: exact Forge and exact JARs; no world, scripts, credentials or unrelated overrides. */
    static void validateArchive(File file,JSONObject expected)throws Exception {
        Map<String,String> required=validate(expected);
        Map<String,Long> sizes=new HashMap<>();
        JSONArray list=expected.getJSONArray("mods");
        for(int i=0;i<list.length();i++){
            JSONObject mod=list.getJSONObject(i);sizes.put(mod.getString("name"),mod.getLong("bytes"));
        }
        Set<String> names=new HashSet<>();
        Set<String> seen=new HashSet<>();
        long expanded=0;boolean manifestSeen=false;
        try(ZipFile zip=new ZipFile(file)){
            Enumeration<? extends ZipEntry> entries=zip.entries();
            while(entries.hasMoreElements()){
                ZipEntry entry=entries.nextElement();String path=entry.getName();
                if(!names.add(path)||names.size()>505)throw new IOException("Entradas ZIP inválidas.");
                if(entry.isDirectory()){
                    if(!path.equals("overrides/")&&!path.equals("overrides/mods/"))throw new IOException("Diretório não permitido.");
                    continue;
                }
                long size=entry.getSize();
                if(size<0||size>MAX_PACK||expanded>MAX_PACK-size)throw new IOException("Pacote expandido excede o limite.");
                expanded+=size;
                if(path.equals("manifest.json")){
                    if(size>262144)throw new IOException("Manifesto ZIP excessivo.");
                    byte[] data;
                    try(InputStream in=zip.getInputStream(entry)){
                        data=PocoBoundedInput.readAtMost(in,262145);}
                    if(data.length!=size)throw new IOException("Manifesto ZIP inválido.");
                    JSONObject mf=new JSONObject(new String(data,StandardCharsets.UTF_8));
                    JSONObject mc=mf.getJSONObject("minecraft");
                    JSONArray loaders=mc.getJSONArray("modLoaders");
                    if(!"minecraftModpack".equals(mf.optString("manifestType"))||mf.optInt("manifestVersion")!=1
                        ||!"overrides".equals(mf.optString("overrides"))||mf.getJSONArray("files").length()!=0
                        ||!expected.getString("minecraft").equals(mc.getString("version"))||loaders.length()!=1
                        ||!("forge-"+expected.getString("forge")).equals(loaders.getJSONObject(0).getString("id")))
                        throw new IOException("Versão do ZIP diverge do anfitrião.");
                    manifestSeen=true;continue;
                }
                String prefix="overrides/mods/";
                if(!path.startsWith(prefix))throw new IOException("Arquivo não permitido no pacote.");
                String name=path.substring(prefix.length());
                if(!required.containsKey(name)||!seen.add(name)||!Objects.equals(sizes.get(name),size))
                    throw new IOException("Mod inesperado: "+name);
                MessageDigest md=MessageDigest.getInstance("SHA-256");
                long total=0;
                try(InputStream in=zip.getInputStream(entry)){
                    byte[] b=new byte[65536];int n;
                    while((n=in.read(b))!=-1){
                        total+=n;if(total>size)throw new IOException("Mod excede tamanho.");md.update(b,0,n);}
                }
                if(total!=size||!required.get(name).equals(sha(md.digest())))throw new IOException("Mod divergente: "+name);
            }
        }
        if(!manifestSeen||!seen.equals(required.keySet()))throw new IOException("Pacote incompleto.");
    }

    private static void installAndJoin(Activity activity,Profile profile,File file,Modpack pack,JSONObject m) {
        installVerified(activity,profile,file,pack,m,id->joinVerified(activity,profile,id,m.optString("address")));
    }

    static void installVerified(Activity activity,Profile profile,File file,Modpack pack,JSONObject m,java.util.function.Consumer<String> done) {
        if(profile==null||Profiles.getSelectedProfile()!=profile||pack==null){
            file.delete();Toast.makeText(activity,"Perfil indisponível.",Toast.LENGTH_LONG).show();return;
        }
        String id="Fold-Sala-"+m.optString("minecraft")+"-"+UUID.randomUUID().toString().substring(0,12);
        if(profile.getRepository().versionIdConflicts(id)){
            file.delete();return;}
        Task<?> install;
        try{
            install=ModpackHelper.getInstallTask(profile,file,id,pack);
        } catch(Exception e){
            file.delete();Toast.makeText(activity,"Não foi possível preparar a instalação.",Toast.LENGTH_LONG).show();return;}
        TaskDialog pane=new TaskDialog(activity,new TaskCancellationAction(AppCompatDialog::dismiss));
        pane.setTitle("Instalando Minecraft, Forge e mods");
        TaskExecutor executor=install.executor(new TaskListener(){
            @Override public void onStop(boolean success,TaskExecutor finished){
                file.delete();
                if(!success){
                    activity.runOnUiThread(()->{
                        if(!activity.isFinishing()&&!activity.isDestroyed())
                            Toast.makeText(activity,"Instalação incompleta. Nenhuma conexão foi iniciada.",Toast.LENGTH_LONG).show();
                    });return;
                }
                new Thread(()->{
                    String error=null;
                    try{
                        if(compare(profile,id,m,validate(m))!=0)throw new IOException("A instalação não corresponde ao anfitrião.");
                    }catch(Exception e){
                        error=e.getMessage()==null?"Falha na conferência.":e.getMessage();}
                    String failure=error;
                    activity.runOnUiThread(()->{
                        if(activity.isFinishing()||activity.isDestroyed())return;
                        if(failure!=null){
                            new AlertDialog.Builder(activity).setTitle("Sincronização incompleta").setMessage(failure).setPositiveButton("OK",null).show();return;}
                        if(Profiles.getSelectedProfile()!=profile){
                            Toast.makeText(activity,"Perfil mudou. Selecione a instalação sincronizada.",Toast.LENGTH_LONG).show();return;}
                        profile.setSelectedVersion(id);
                        done.accept(id);
                    });
                },"PocoSyncVerifyInstalled").start();
            }
        });
        pane.setExecutor(executor);pane.show();executor.start();
    }
}
