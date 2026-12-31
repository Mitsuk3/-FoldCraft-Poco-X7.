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
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.zip.*;
import javax.net.ssl.HttpsURLConnection;

/** Temporary authenticated room pack relay. Never exports saves, accounts or configs. */
final class PocoLobbyPack {
    private static final String URL_BASE="https://mitsuk3-foldcraft-lobby.mitsuk3-starling.workers.dev/v1/lobby/";
    private static final long MAX=96L*1048576;
    private static final int CHUNK=524288;
    /** Partes enviadas/baixadas ao mesmo tempo: cada pedido espera a ida e volta até o serviço da sala. */
    private static final int PARALLEL=4;
    private static final int ATTEMPTS=4;
    /** Mods gravados sem recompressão; o deslocamento de cada um vai no manifesto. */
    private static final String LAYOUT="stored-v1";
    private static final AtomicBoolean uploading=new AtomicBoolean(), downloading=new AtomicBoolean();
    private PocoLobbyPack(){}

    private static final class HttpStatus extends IOException {
        final int status;
        HttpStatus(int status){
            super("Pacote da sala indisponível (HTTP "+status+").");this.status=status;}
        boolean retryable(){
            return status==408||status==429||status>=500;}
    }

    private interface Part {
        void run(int index) throws Exception;
    }

    /**
     * Roda as partes em paralelo, repetindo cada uma algumas vezes em falhas de rede.
     * Para na primeira falha definitiva (recusa do serviço, pacote trocado).
     */
    private static void parallel(List<Integer> indexes,Part part)throws Exception{
        if(indexes.isEmpty())return;
        ExecutorService pool=Executors.newFixedThreadPool(Math.min(PARALLEL,indexes.size()));
        AtomicReference<Exception> failure=new AtomicReference<>();
        try{
            List<Future<?>> jobs=new ArrayList<>(indexes.size());
            for(int index:indexes)jobs.add(pool.submit(()->{
                Exception last=null;
                for(int attempt=0;attempt<ATTEMPTS;attempt++){
                    if(failure.get()!=null||Thread.currentThread().isInterrupted())return null;
                    try{
                        part.run(index);return null;
                    }catch(HttpStatus e){
                        last=e;if(!e.retryable())break;
                    }catch(IOException e){
                        last=e;
                    }catch(Exception e){
                        last=e;break;
                    }
                    if(attempt+1<ATTEMPTS)Thread.sleep(500L<<attempt);
                }
                failure.compareAndSet(null,last);
                return null;
            }));
            for(Future<?> job:jobs){
                try{
                    job.get();
                }catch(ExecutionException e){
                    Throwable cause=e.getCause();
                    failure.compareAndSet(null,cause instanceof Exception?(Exception)cause:new IOException(cause));
                }
                if(failure.get()!=null)break;
            }
        }catch(InterruptedException e){
            Thread.currentThread().interrupt();
            failure.compareAndSet(null,new IOException("Transferência interrompida.",e));
        }finally{
            pool.shutdownNow();
        }
        if(failure.get()!=null)throw failure.get();
    }

    /** Conta e resume (SHA-256) tudo o que passa, para saber o deslocamento de cada mod no ZIP. */
    private static final class CountingOutput extends FilterOutputStream {
        long count;final MessageDigest digest;
        CountingOutput(OutputStream out)throws Exception{
            super(out);digest=MessageDigest.getInstance("SHA-256");}
        @Override public void write(int b)throws IOException{
            out.write(b);digest.update((byte)b);count++;}
        @Override public void write(byte[] b,int off,int len)throws IOException{
            out.write(b,off,len);digest.update(b,off,len);count+=len;}
    }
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
            if(status!=200)throw new HttpStatus(status);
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
            File file=null;String error=null;boolean published=false;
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
                report(a,d,0,"Conferindo os mods");
                // Primeira leitura: SHA-256 e CRC de cada mod (o ZIP sem recompressão precisa do CRC antes)
                byte[] buf=new byte[131072];
                String[] hashes=new String[mods.length];long[] crcs=new long[mods.length];
                for(int i=0;i<mods.length;i++){
                    MessageDigest hash=MessageDigest.getInstance("SHA-256");CRC32 crc=new CRC32();
                    try(InputStream in=new FileInputStream(mods[i])){
                        int n;while((n=in.read(buf))!=-1){
                            hash.update(buf,0,n);crc.update(buf,0,n);}
                    }
                    hashes[i]=PocoHostSync.sha(hash.digest());crcs[i]=crc.getValue();
                }
                published=unchanged(code,member,forge,mods,hashes);
                if(!published){
                report(a,d,0,"Montando o pacote");
                JSONArray list=new JSONArray();
                file=File.createTempFile("fold-sala-",".zip",a.getCacheDir());
                CountingOutput counter=new CountingOutput(new BufferedOutputStream(new FileOutputStream(file),262144));
                long[] headers=new long[mods.length],offsets=new long[mods.length];
                try(ZipOutputStream zip=new ZipOutputStream(counter)){
                    zip.putNextEntry(new ZipEntry("manifest.json"));zip.write(manifest.toString().getBytes(StandardCharsets.UTF_8));zip.closeEntry();
                    long all=0;
                    for(int i=0;i<mods.length;i++){
                        File mod=mods[i];long length=mod.length();
                        ZipEntry entry=new ZipEntry("overrides/mods/"+mod.getName());
                        // Mods já são JARs comprimidos: gravar sem recomprimir poupa CPU e deixa o mod num trecho contínuo
                        entry.setMethod(ZipEntry.STORED);entry.setSize(length);entry.setCompressedSize(length);entry.setCrc(crcs[i]);
                        headers[i]=counter.count;
                        zip.putNextEntry(entry);
                        long offset=counter.count;offsets[i]=offset;
                        MessageDigest hash=MessageDigest.getInstance("SHA-256");long written=0;
                        try(InputStream in=new FileInputStream(mod)){
                            int n;while((n=in.read(buf))!=-1){
                                written+=n;all+=n;if(all>MAX||written>length)throw new IOException("Pacote supera limite.");hash.update(buf,0,n);zip.write(buf,0,n);}
                        }
                        zip.closeEntry();
                        if(written!=length||!hashes[i].equals(PocoHostSync.sha(hash.digest())))throw new IOException("O mod mudou durante o envio: "+mod.getName());
                        list.put(new JSONObject().put("name",mod.getName()).put("bytes",written).put("sha256",hashes[i]).put("offset",offset));
                    }
                }
                if(file.length()>MAX)throw new IOException("Pacote supera 96 MiB.");
                if(file.length()!=counter.count)throw new IOException("Pacote gravado incompleto.");
                JSONObject m=new JSONObject().put("minecraft",mc).put("forge",forge).put("address","lobby").put("bytes",file.length()).put("sha256",PocoHostSync.sha(counter.digest.digest())).put("mods",list);
                try{
                    verifyOffsets(file,mods,headers,offsets);m.put("layout",LAYOUT);
                }catch(IOException layout){
                    // Sem deslocamentos confiáveis, os convidados baixam o pacote inteiro (como antes)
                    for(int i=0;i<list.length();i++)list.getJSONObject(i).remove("offset");
                }
                PocoHostSync.validateArchive(file,m);
                JSONObject begin=request("pack-begin",auth(code,member).put("manifest",m));
                String generation=begin.getString("generation");if(begin.getInt("chunk")!=CHUNK)throw new IOException("Protocolo incompatível.");
                long length=file.length();File pack=file;AtomicLong sent=new AtomicLong();
                report(a,d,0,"Enviando mods aos convidados aprovados");
                parallel(PocoPackRanges.all(length,CHUNK),index->{
                    int requested=PocoPackRanges.chunkLength(length,CHUNK,index);
                    byte[] data=new byte[requested];
                    try(RandomAccessFile in=new RandomAccessFile(pack,"r")){
                        in.seek((long)index*CHUNK);in.readFully(data);}
                    request("pack-put",auth(code,member).put("generation",generation).put("index",index).put("data",Base64.encodeToString(data,Base64.NO_WRAP)));
                    long total=sent.addAndGet(requested);
                    report(a,d,(int)(100*total/length),"Enviando mods aos convidados aprovados");
                });
                request("pack-finish",auth(code,member).put("generation",generation));
                }
            }catch(Exception e){
                error=e.getMessage()==null?"Falha no envio.":e.getMessage();
            } finally{
                if(file!=null)file.delete();uploading.set(false);}
            String failure=error;boolean already=published;a.runOnUiThread(()->{
                if(alive(a)){
                d.dismiss();toast(a,failure!=null?failure:already?"Os mods já estavam disponíveis na sala; nada precisou ser enviado.":"Pacote disponível na sala por até 6 horas.");
            }
            });
        },"PocoLobbyPackUpload").start();
    }
    /** Confere que cada deslocamento aponta logo depois do cabeçalho local do mod certo no ZIP. */
    private static void verifyOffsets(File file,File[] mods,long[] headers,long[] offsets)throws IOException{
        try(RandomAccessFile in=new RandomAccessFile(file,"r")){
            byte[] head=new byte[30];
            for(int i=0;i<mods.length;i++){
                byte[] name=("overrides/mods/"+mods[i].getName()).getBytes(StandardCharsets.UTF_8);
                in.seek(headers[i]);in.readFully(head);
                int nameLength=(head[26]&255)|(head[27]&255)<<8,extra=(head[28]&255)|(head[29]&255)<<8;
                boolean signature=head[0]==0x50&&head[1]==0x4b&&head[2]==3&&head[3]==4;
                byte[] stored=new byte[nameLength];in.readFully(stored);
                if(!signature||!Arrays.equals(stored,name)||headers[i]+30+nameLength+extra!=offsets[i])
                    throw new IOException("Pacote com estrutura inesperada.");
            }
        }
    }

    /** O pacote já publicado na sala tem exatamente estes mods? Então não há o que enviar de novo. */
    private static boolean unchanged(String code,String member,String forge,File[] mods,String[] hashes){
        try{
            JSONObject info=request("pack-info",auth(code,member));
            JSONObject m=info.getJSONObject("manifest");
            if(info.getInt("chunk")!=CHUNK||!forge.equals(m.optString("forge")))return false;
            Map<String,String> remote=PocoHostSync.validate(m);
            if(remote.size()!=mods.length)return false;
            for(int i=0;i<mods.length;i++)if(!hashes[i].equals(remote.get(mods[i].getName())))return false;
            return true;
        }catch(Exception e){
            return false;
        }
    }

    /**
     * Trechos (deslocamento, tamanho) dos mods que faltam ou mudaram no convidado, ou null quando
     * o pacote não tem o formato com deslocamentos (anfitrião com versão antiga) ou é melhor baixar tudo.
     */
    private static Map<String,long[]> missingRanges(java.nio.file.Path run, JSONObject manifest, Map<String,String> required, long bytes) {
        try {
            if (!LAYOUT.equals(manifest.optString("layout"))) return null;
            JSONArray mods = manifest.getJSONArray("mods");
            Map<String,long[]> all = new HashMap<>();
            for (int i = 0; i < mods.length(); i++) {
                JSONObject mod = mods.getJSONObject(i);
                if (!mod.has("offset")) return null;
                long offset = mod.getLong("offset"), size = mod.getLong("bytes");
                if (offset < 0 || size < 0 || offset > bytes || size > bytes - offset) return null;
                all.put(mod.getString("name"), new long[]{offset, size});
            }
            File dir = run.resolve("mods").toFile();
            Map<String,long[]> wanted = new LinkedHashMap<>();
            long need = 0;
            for (Map.Entry<String,String> e : required.entrySet()) {
                File local = new File(dir, e.getKey());
                if (local.isFile() && !Files.isSymbolicLink(local.toPath()) && e.getValue().equals(PocoHostSync.digest(local))) continue;
                long[] range = all.get(e.getKey());
                if (range == null) return null;
                wanted.put(e.getKey(), range);
                need += range[1];
            }
            // Faltando quase tudo, o pacote inteiro dá a conferência extra do ZIP pelo mesmo custo
            return need * 10 >= bytes * 9 ? null : wanted;
        } catch (Exception e) {
            return null;
        }
    }

    /** Baixa as partes pedidas em paralelo e grava cada uma no seu lugar do arquivo. */
    private static void fetch(Activity a, ProgressDialog d, String code, String member, String generation,
                              File file, long bytes, List<Integer> parts) throws Exception {
        long wanted = 0;
        for (int index : parts) wanted += PocoPackRanges.chunkLength(bytes, CHUNK, index);
        long goal = Math.max(1, wanted);
        AtomicLong got = new AtomicLong();
        report(a, d, 0, "Baixando mods do anfitrião");
        try (RandomAccessFile out = new RandomAccessFile(file, "rw")) {
            out.setLength(bytes);
            parallel(parts, index -> {
                JSONObject part = request("pack-get", auth(code, member).put("generation", generation).put("index", index));
                byte[] data = Base64.decode(part.getString("data"), Base64.DEFAULT);
                if (data.length != PocoPackRanges.chunkLength(bytes, CHUNK, index)) throw new IOException("Parte inválida.");
                synchronized (out) {
                    out.seek((long) index * CHUNK);
                    out.write(data);
                }
                long total = got.addAndGet(data.length);
                report(a, d, (int) (100 * total / goal), "Baixando mods do anfitrião");
            });
        }
    }

    /** Lê um trecho do arquivo baixado, sem passar do fim do mod. */
    private static final class RangeInput extends InputStream {
        private final RandomAccessFile file;
        private long position;
        private final long end;
        RangeInput(File source, long offset, long length) throws IOException {
            file = new RandomAccessFile(source, "r");
            position = offset;
            end = offset + length;
        }
        @Override public int read() throws IOException {
            byte[] one = new byte[1];
            return read(one, 0, 1) < 0 ? -1 : one[0] & 255;
        }
        @Override public int read(byte[] b, int off, int len) throws IOException {
            if (position >= end) return -1;
            file.seek(position);
            int n = file.read(b, off, (int) Math.min(len, end - position));
            if (n > 0) position += n;
            return n;
        }
        @Override public void close() throws IOException {
            file.close();
        }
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
                    java.nio.file.Path run = profile.getRepository().getRunDirectory(selected).toPath();
                    // Com o pacote novo (mods sem recompressão e com deslocamento), baixa só as partes
                    // dos mods que faltam ou mudaram; senão baixa o pacote inteiro, também em paralelo
                    Map<String,long[]> wanted = missingRanges(run, manifest, required, bytes);
                    file = File.createTempFile("astra-mods-", ".zip", a.getCacheDir());
                    if (wanted != null) {
                        List<long[]> ranges = new ArrayList<>(wanted.values());
                        fetch(a, d, code, member, generation, file, bytes, PocoPackRanges.chunksFor(ranges, bytes, CHUNK));
                    } else {
                        fetch(a, d, code, member, generation, file, bytes, PocoPackRanges.all(bytes, CHUNK));
                        report(a, d, 100, "Conferindo o pacote");
                        if (!PocoHostSync.digest(file).equals(manifest.getString("sha256")))
                            throw new IOException("SHA-256 divergente.");
                        PocoHostSync.validateArchive(file, manifest);
                    }
                    JSONObject latest = request("pack-info", auth(code, member));
                    if (!generation.equals(latest.getString("generation"))) throw new IOException("O anfitrião atualizou o pacote.");
                    if (!alive(a) || Profiles.getSelectedProfile() != profile
                            || !Objects.equals(Profiles.getSelectedVersion(), selected)
                            || com.tungsten.fcl.activity.JVMActivity.isGameRunning())
                        throw new IOException("Feche o jogo e mantenha o perfil selecionado para sincronizar.");
                    if (run.toFile().getUsableSpace() < expanded) throw new IOException("Espaço insuficiente na pasta do jogo.");
                    report(a, d, 100, "Instalando os mods");
                    if (wanted != null) {
                        File pack = file;
                        // Cada mod é conferido pelo SHA-256 do manifesto antes de entrar na pasta mods
                        PocoModsOnly.apply(run, name -> {
                            long[] range = wanted.get(name);
                            return range == null ? null : new RangeInput(pack, range[0], range[1]);
                        }, required);
                    } else {
                        try (ZipFile zip = new ZipFile(file)) {
                            PocoModsOnly.apply(run, zip, required);
                        }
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
