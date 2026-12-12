package com.tungsten.fcl.ui.multiplayer;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.util.Base64;
import android.widget.Toast;
import com.tungsten.fcl.setting.Profile;
import com.tungsten.fcl.setting.Profiles;
import com.tungsten.fcl.game.FCLGameRepository;
import com.tungsten.fclcore.game.Library;
import com.tungsten.fclcore.game.Version;
import org.json.*;
import java.io.*;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.*;
import javax.net.ssl.HttpsURLConnection;

/** Temporary authenticated room pack relay. Never exports saves, accounts or configs. */
final class PocoLobbyPack {
    private static final String URL_BASE="https://mitsuk3-foldcraft-lobby.mitsuk3-starling.workers.dev/v1/lobby/";
    private static final long MAX=96L*1048576;
    private static final int CHUNK=524288;
    private static final AtomicBoolean uploading=new AtomicBoolean(), downloading=new AtomicBoolean();
    private PocoLobbyPack(){}
    private static boolean alive(Activity a){
        return !a.isFinishing()&&!a.isDestroyed();}
    private static void toast(Activity a,String s){
        if(alive(a))Toast.makeText(a,s,Toast.LENGTH_LONG).show();}
    private static JSONObject auth(String code,String member)throws Exception{
        return new JSONObject().put("code",code).put("member",member);}
    private static JSONObject request(String op,JSONObject body)throws Exception{
        HttpsURLConnection c=(HttpsURLConnection)new URL(URL_BASE+op).openConnection();
        try{
            c.setConnectTimeout(15000);c.setReadTimeout(45000);c.setInstanceFollowRedirects(false);
            c.setRequestMethod("POST");c.setDoOutput(true);c.setRequestProperty("Content-Type","application/json");
            byte[] bytes=body.toString().getBytes(StandardCharsets.UTF_8);c.setFixedLengthStreamingMode(bytes.length);
            try(OutputStream o=c.getOutputStream()){
                o.write(bytes);}
            int status=c.getResponseCode();
            if(status!=200)throw new IOException("Pacote da sala indisponível (HTTP "+status+").");
            try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] buf=new byte[8192];int n;
                while((n=in.read(buf))!=-1){
                    if(out.size()+n>800000)throw new IOException("Resposta excessiva.");out.write(buf,0,n);}
                return new JSONObject(new String(out.toByteArray(),StandardCharsets.UTF_8));
            }
        }finally{
            c.disconnect();}
    }
    private static ProgressDialog progress(Activity a,String text){
        ProgressDialog d=new ProgressDialog(a);d.setTitle(text);d.setProgressStyle(ProgressDialog.STYLE_HORIZONTAL);d.setMax(100);d.setCancelable(false);d.show();return d;
    }
    private static void report(Activity a,ProgressDialog d,int value,String message){
        a.runOnUiThread(()->{
            if(alive(a)){
            d.setMessage(message);d.setProgress(value);
        }
        });
    }
    static void publish(Activity a,String code,String member){
        if(!uploading.compareAndSet(false,true)){
            toast(a,"Já existe um envio em andamento.");return;}
        Profile profile=Profiles.getSelectedProfile();String id=Profiles.getSelectedVersion();
        ProgressDialog d=progress(a,"Preparando pacote do anfitrião");
        new Thread(()->{
            File file=null;String error=null;
            try{
                if(profile==null||id==null)throw new IOException("Selecione uma versão Forge.");
                FCLGameRepository repo=profile.getRepository();Version v=repo.getVersion(id).resolve(repo);
                String mc=repo.getGameVersion(id).orElse("");String forge="";
                for(Library l:v.getLibraries())if(l.getName().startsWith("net.minecraftforge:forge:")&&l.getVersion().startsWith(mc+"-")){
                    forge=l.getVersion().substring(mc.length()+1);break;}
                if(!"1.15.2".equals(mc)||!forge.matches("31\\.[0-9]+\\.[0-9]+"))throw new IOException("Publicação disponível para Forge 1.15.2 nesta revisão.");
                File dir=new File(repo.getRunDirectory(id),"mods");
                File[] mods=dir.listFiles(f->f.isFile()&&f.getName().toLowerCase(Locale.ROOT).endsWith(".jar"));
                if(dir.exists()&&mods==null)throw new IOException("Não foi possível ler mods.");
                if(mods==null)mods=new File[0];if(mods.length>500)throw new IOException("Mais de 500 mods.");
                Arrays.sort(mods,Comparator.comparing(File::getName));
                long size=0;
                for(File mod:mods){
                    if(Files.isSymbolicLink(mod.toPath())||!mod.getName().matches("[A-Za-z0-9._ +()\\-]{1,200}"))throw new IOException("Nome de mod incompatível: "+mod.getName());
                    if(mod.length()>MAX-size)throw new IOException("Pacote supera 96 MiB.");size+=mod.length();
                }
                JSONObject mcManifest=new JSONObject().put("version",mc).put("modLoaders",new JSONArray().put(new JSONObject().put("id","forge-"+forge).put("primary",true)));
                JSONObject manifest=new JSONObject().put("manifestType","minecraftModpack").put("manifestVersion",1).put("name","Fold Sala "+code).put("version","1.0").put("author","Anfitriao").put("minecraft",mcManifest).put("files",new JSONArray()).put("overrides","overrides");
                JSONArray list=new JSONArray();
                file=File.createTempFile("fold-sala-",".zip",a.getCacheDir());
                try(ZipOutputStream zip=new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(file)))){
                    zip.putNextEntry(new ZipEntry("manifest.json"));zip.write(manifest.toString().getBytes(StandardCharsets.UTF_8));zip.closeEntry();
                    byte[] buf=new byte[65536];long all=0;
                    for(File mod:mods){
                        MessageDigest hash=MessageDigest.getInstance("SHA-256");long written=0;
                        zip.putNextEntry(new ZipEntry("overrides/mods/"+mod.getName()));
                        try(InputStream in=new BufferedInputStream(new FileInputStream(mod))){
                            int n;while((n=in.read(buf))!=-1){
                                written+=n;all+=n;if(all>MAX)throw new IOException("Pacote supera limite.");hash.update(buf,0,n);zip.write(buf,0,n);}
                        }
                        zip.closeEntry();list.put(new JSONObject().put("name",mod.getName()).put("bytes",written).put("sha256",PocoHostSync.sha(hash.digest())));
                    }
                }
                if(file.length()>MAX)throw new IOException("Pacote supera 96 MiB.");
                JSONObject m=new JSONObject().put("minecraft",mc).put("forge",forge).put("address","lobby").put("bytes",file.length()).put("sha256",PocoHostSync.digest(file)).put("mods",list);
                PocoHostSync.validateArchive(file,m);
                JSONObject begin=request("pack-begin",auth(code,member).put("manifest",m));
                String generation=begin.getString("generation");if(begin.getInt("chunk")!=CHUNK)throw new IOException("Protocolo incompatível.");
                try(InputStream in=new BufferedInputStream(new FileInputStream(file))){
                    long total=0;int index=0;
                    while(total<file.length()){
                        int requested=(int)Math.min(CHUNK,file.length()-total);
                        byte[] data=PocoBoundedInput.readAtMost(in,requested);
                        if(data.length!=requested)throw new EOFException("Arquivo incompleto.");
                        request("pack-put",auth(code,member).put("generation",generation).put("index",index++).put("data",Base64.encodeToString(data,Base64.NO_WRAP)));
                        total+=data.length;report(a,d,(int)(100*total/file.length()),"Enviando mods aos convidados aprovados");
                    }
                }
                request("pack-finish",auth(code,member).put("generation",generation));
            }catch(Exception e){
                error=e.getMessage()==null?"Falha no envio.":e.getMessage();
            } finally{
                if(file!=null)file.delete();uploading.set(false);}
            String failure=error;a.runOnUiThread(()->{
                if(alive(a)){
                d.dismiss();toast(a,failure==null?"Pacote disponível na sala por até 6 horas.":failure);
            }
            });
        },"PocoLobbyPackUpload").start();
    }
    static boolean uploading() {
        return uploading.get();
    }
    private static void requireInstalledVersion(Profile profile, String id, JSONObject m) throws Exception {
        if (profile == null || id == null || !profile.getRepository().hasVersion(id))
            throw new IOException("Selecione uma instalação existente de Minecraft e Forge.");
        FCLGameRepository repo = profile.getRepository();
        String game = repo.getGameVersion(id).orElse("");
        Version version = repo.getVersion(id).resolve(repo);
        boolean forge = false;
        for (Library lib : version.getLibraries()) {
            if (lib.getName().startsWith("net.minecraftforge:forge:")
                    && lib.getVersion().equals(game + "-" + m.getString("forge"))) forge = true;
        }
        if (!game.equals(m.getString("minecraft")) || !forge)
            throw new IOException("A versão instalada não é compatível com a sala. Nenhuma versão será baixada ou trocada.");
    }
    static void download(Activity a, String code, String member, Runnable ready) {
        if (!downloading.compareAndSet(false, true)) {
            toast(a, "Sincronização em andamento.");
            return;
        }
        Profile profile = Profiles.getSelectedProfile();
        String selected = Profiles.getSelectedVersion();
        ProgressDialog d = progress(a, "Sincronizando somente os mods");
        new Thread(() -> {
            File file = null;
            String error = null;
            try {
                JSONObject info = request("pack-info", auth(code, member));
                JSONObject manifest = info.getJSONObject("manifest");
                if (info.getInt("chunk") != CHUNK || manifest.getLong("bytes") > MAX)
                    throw new IOException("Pacote incompatível.");
                Map<String,String> required = PocoHostSync.validate(manifest);
                requireInstalledVersion(profile, selected, manifest);
                long expanded = 0;
                JSONArray mods = manifest.getJSONArray("mods");
                for (int i = 0; i < mods.length(); i++) {
                    long size = mods.getJSONObject(i).getLong("bytes");
                    if (size < 0 || size > MAX - expanded) throw new IOException("Pacote expandido excede 96 MiB.");
                    expanded += size;
                }
                if (PocoHostSync.compare(profile, selected, manifest, required) != 0) {
                    long bytes = manifest.getLong("bytes");
                    if (a.getCacheDir().getUsableSpace() < bytes + 64L * 1048576)
                        throw new IOException("Espaço insuficiente.");
                    String generation = info.getString("generation");
                    file = File.createTempFile("astra-mods-", ".zip", a.getCacheDir());
                    MessageDigest hash = MessageDigest.getInstance("SHA-256");
                    try (OutputStream out = new BufferedOutputStream(new FileOutputStream(file))) {
                        long total = 0;
                        int i = 0;
                        while (total < bytes) {
                            JSONObject part = request("pack-get", auth(code, member).put("generation", generation).put("index", i++));
                            byte[] data = Base64.decode(part.getString("data"), Base64.DEFAULT);
                            if (data.length != Math.min(CHUNK, bytes - total)) throw new IOException("Parte inválida.");
                            hash.update(data);
                            out.write(data);
                            total += data.length;
                            report(a, d, (int)(100 * total / bytes), "Baixando mods do anfitrião");
                        }
                    }
                    if (!PocoHostSync.sha(hash.digest()).equals(manifest.getString("sha256")))
                        throw new IOException("SHA-256 divergente.");
                    PocoHostSync.validateArchive(file, manifest);
                    JSONObject latest = request("pack-info", auth(code, member));
                    if (!generation.equals(latest.getString("generation"))) throw new IOException("O anfitrião atualizou o pacote.");
                    if (!alive(a) || Profiles.getSelectedProfile() != profile
                            || !Objects.equals(Profiles.getSelectedVersion(), selected)
                            || com.tungsten.fcl.activity.JVMActivity.isGameRunning())
                        throw new IOException("Feche o jogo e mantenha o perfil selecionado para sincronizar.");
                    java.nio.file.Path run = profile.getRepository().getRunDirectory(selected).toPath();
                    if (run.toFile().getUsableSpace() < expanded) throw new IOException("Espaço insuficiente na pasta do jogo.");
                    try (ZipFile zip = new ZipFile(file)) {
                        PocoModsOnly.apply(run, zip, required);
                    }
                }
                if (PocoHostSync.compare(profile, selected, manifest, required) != 0)
                    throw new IOException("A lista final não corresponde aos mods do anfitrião.");
            } catch (Exception e) {
                error = e.getMessage() == null ? "Falha na sincronização." : e.getMessage();
            } finally {
                if (file != null) file.delete();
                downloading.set(false);
            }
            String failure = error;
            a.runOnUiThread(() -> {
                if (!alive(a)) return;
                d.dismiss();
                if (failure != null) {
                    new AlertDialog.Builder(a).setTitle("Sincronização incompleta").setMessage(failure).setPositiveButton("OK", null).show();
                    return;
                }
                if (Profiles.getSelectedProfile() != profile || !Objects.equals(Profiles.getSelectedVersion(), selected)) {
                    toast(a, "Perfil alterado.");
                    return;
                }
                toast(a, "Mods sincronizados. Minecraft e Forge mantidos.");
                ready.run();
            });
        }, "AstraModsOnlyDownload").start();
    }
}
