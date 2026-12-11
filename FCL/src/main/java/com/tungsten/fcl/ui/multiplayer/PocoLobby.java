package com.tungsten.fcl.ui.multiplayer;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.os.*;
import android.util.Base64;
import android.view.View;
import android.widget.*;
import com.tungsten.fcl.activity.MainActivity;
import com.tungsten.fcl.setting.Accounts;
import com.tungsten.fclcore.auth.Account;
import com.tungsten.fclcore.auth.offline.*;
import com.tungsten.fclcore.auth.yggdrasil.TextureModel;
import com.tungsten.fcl.terracotta.Terracotta;
import com.tungsten.fcl.terracotta.TerracottaState;
import org.json.*;
import java.io.*;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.*;
import javax.net.ssl.HttpsURLConnection;

public final class PocoLobby {
    private static final String URL_BASE="https://mitsuk3-foldcraft-lobby.mitsuk3-starling.workers.dev/v1/lobby/";
    private static final Handler UI=new Handler(Looper.getMainLooper());
    private static volatile Room activeHost;
    private static Room voiceLaunch;
    private static volatile JSONArray peerSkins=new JSONArray();
    private static String nativePublished="";
    private static String nativePublishing="";
    private static long heartbeatGeneration;
    public static String displayInvite(Activity a,String fallback) {
        String code=a.getIntent().getStringExtra("POCO_LOBBY_CODE");
        return code!=null&&code.matches("[0-9]{5}")?code:fallback;
    }
    private PocoLobby(){}
    private record Room(String code,String member,String id,boolean owner) {}
    private interface Result { void done(JSONObject value); }
    private static JSONObject obj(Object... pairs) {
        JSONObject o=new JSONObject();
        try{
            for(int i=0;i<pairs.length;i+=2)o.put((String)pairs[i],pairs[i+1]);
            } catch(JSONException e){
            throw new IllegalArgumentException(e);
            }
        return o;
    }
    private static JSONObject auth(Room r){
        return obj("code",r.code,"member",r.member);}
    private static boolean alive(Activity a){
        return !a.isFinishing()&&!a.isDestroyed();}
    private static void message(Context c,String s){
        Toast.makeText(c,s,Toast.LENGTH_LONG).show();}
    private static JSONObject request(String op,JSONObject body)throws Exception{
        HttpsURLConnection c=(HttpsURLConnection)new URL(URL_BASE+op).openConnection();
        try{
            c.setConnectTimeout(10000);c.setReadTimeout(15000);c.setInstanceFollowRedirects(false);
            c.setRequestMethod("POST");c.setDoOutput(true);c.setRequestProperty("Content-Type","application/json");
            byte[] data=body.toString().getBytes(StandardCharsets.UTF_8);
            c.setFixedLengthStreamingMode(data.length);
            try(OutputStream out=c.getOutputStream()){
                out.write(data);
                }
            int status=c.getResponseCode();
            if(status!=200)throw new IOException(status==429?"Muitas tentativas. Tente mais tarde.":status==404?"Sala indisponível ou convite expirado.":"Serviço indisponível (HTTP "+status+").");
            try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] b=new byte[4096];int n;while((n=in.read(b))!=-1){
                    if(out.size()+n>240000)throw new IOException("Resposta excessiva.");out.write(b,0,n);}
                return new JSONObject(out.toString("UTF-8"));
            }
        }finally{
            c.disconnect();
            }
    }
    private static void async(Activity a,String op,JSONObject body,Result result,boolean quiet){
        new Thread(()->{
            JSONObject value=null;String error=null;
            try{
                value=request(op,body);
                }catch(Exception e){
                error=e.getMessage();
                }
            JSONObject v=value;String err=error;
            UI.post(()->{
                if(!alive(a))return;if(v==null){
                if(!quiet)message(a,err==null?"Falha de conexão.":err);result.done(null);
                }else result.done(v);});
        },"PocoLobby-"+op).start();
    }
    static void friendsRequest(Activity a, String op, JSONObject body, java.util.function.Consumer<JSONObject> done) {
        async(a, op, body, result -> {
            if (result != null) done.accept(result);
        }, false);
    }
    public static void showFriendsOnline(Context c) {
        if (c instanceof Activity a) {
            Room room = saved(a);
            AstraFriendsOnline.show(a, room == null ? "" : room.code, room == null ? "" : room.member);
        }
    }
    private static android.content.SharedPreferences prefs(Context c){
        return c.getSharedPreferences("poco_lobby_private",Context.MODE_PRIVATE);}
    private static void remember(Context c,Room r){
        prefs(c).edit().putString("code",r.code).putString("member",r.member).putString("id",r.id).putBoolean("owner",r.owner).apply();}
    private static Room saved(Context c){
        var p=prefs(c);String code=p.getString("code",""),key=p.getString("member","");
        return code.matches("[0-9]{5}")&&key.matches("[0-9a-f]{48}")?new Room(code,key,p.getString("id",""),p.getBoolean("owner",false)):null;
    }
    private static String currentNick(){
        Account a=Accounts.getSelectedAccount();return a instanceof OfflineAccount?a.getUsername():"";}
    private static OfflineAccount localNick(String nick){
        for(Account a:Accounts.getAccounts())if(a instanceof OfflineAccount o&&o.getUsername().equals(nick)){
            Accounts.setSelectedAccount(o);return o;
            }
        OfflineAccount a=Accounts.FACTORY_OFFLINE.create(nick,OfflineAccountFactory.getUUIDFromUserName(nick));
        Accounts.addAccount(a);Accounts.setSelectedAccount(a);return a;
    }
    private static JSONObject identity(String nick,boolean share){
        OfflineAccount a=localNick(nick);String encoded="";boolean slim=false;
        if(share&&a.getSkin()!=null&&a.getSkin().localSkinPath()!=null){
            try{
                File file=new File(a.getSkin().localSkinPath());
                if(file.isFile()&&file.length()<=2*1024*1024){
                    BitmapFactory.Options bounds=new BitmapFactory.Options();bounds.inJustDecodeBounds=true;
                    BitmapFactory.decodeFile(file.getPath(),bounds);
                    if(bounds.outWidth==64&&(bounds.outHeight==32||bounds.outHeight==64)){
                        Bitmap bitmap=BitmapFactory.decodeFile(file.getPath());
                        if(bitmap!=null){
                            ByteArrayOutputStream out=new ByteArrayOutputStream();
                            bitmap.compress(Bitmap.CompressFormat.PNG,100,out);bitmap.recycle();
                            String b=Base64.encodeToString(out.toByteArray(),Base64.NO_WRAP);
                            if(b.length()<=24000)encoded=b;
                        }
                    }
                }
                slim=a.getSkin().textureModel()==TextureModel.ALEX;
            }catch(Exception ignored){}
        }
        return obj("nick",nick,"skin",encoded,"slim",slim);
    }
    private static EditText field(Activity a,String hint,String value){
        EditText e=new EditText(a);e.setSingleLine(true);e.setHint(hint);e.setText(value);AstraLobbyPanel.field(a,e);return e;}
    private static LinearLayout column(Activity a){
        LinearLayout l=new LinearLayout(a);l.setOrientation(LinearLayout.VERTICAL);int p=(int)(16*a.getResources().getDisplayMetrics().density);l.setPadding(p,p,p,p);return l;}
    private static CheckBox share(Activity a){
        CheckBox c=new CheckBox(a);c.setText("Compartilhar minha skin importada com os jogadores aprovados");c.setChecked(true);return c;}
    public static void create(Context c){
        if(!(c instanceof Activity a))return;
        LinearLayout form=column(a);EditText name=field(a,"Nome da sala","Meu mundo");EditText nick=field(a,"Apelido (sem cadastro)",currentNick());
        form.addView(AstraLobbyPanel.text(a,"Nome da sala",13,true));AstraLobbyPanel.add(form,name,a);
        form.addView(AstraLobbyPanel.text(a,"Apelido",13,true));AstraLobbyPanel.add(form,nick,a);
        RadioGroup types=new RadioGroup(a);RadioButton p2p=new RadioButton(a),cloud=new RadioButton(a);
        p2p.setId(View.generateViewId());cloud.setId(View.generateViewId());
        p2p.setText("P2P — LAN virtual");cloud.setText("Servidor — permanece ativo quando você sai");
        AstraLobbyPanel.choice(p2p);AstraLobbyPanel.choice(cloud);
        form.addView(AstraLobbyPanel.text(a,"Tipo de hospedagem",13,true));
        types.addView(p2p);types.addView(cloud);types.check(p2p.getId());form.addView(types);
        CheckBox share=share(a);AstraLobbyPanel.choice(share);form.addView(share);
        CheckBox sharePack=new CheckBox(a);sharePack.setText("Compartilhar somente mods JAR com convidados aprovados (ative apenas se puder redistribuir)");sharePack.setChecked(true);AstraLobbyPanel.choice(sharePack);form.addView(sharePack);
        TextView info=AstraLobbyPanel.text(a,"P2P roda no aparelho. Servidor dedicado precisa estar configurado.",13,false);
        form.addView(info,0);
        LinearLayout footer=AstraLobbyPanel.column(a);
        AlertDialog createDialog=AstraLobbyPanel.create(a,"Criar host","MULTIJOGADOR  /  NOVA SALA",form,footer);
        Button cancel=AstraLobbyPanel.button(a,"Cancelar",false,createDialog::dismiss);
        Button create=AstraLobbyPanel.button(a,"Criar sala",true,()->{
                String n=nick.getText().toString().trim(),room=name.getText().toString().trim();
                if(!n.matches("[A-Za-z0-9_]{1,16}")||room.isEmpty()||room.length()>48){
                    message(a,"Confira o apelido e o nome da sala.");return;
                    }
                String mode=types.getCheckedRadioButtonId()==cloud.getId()?"cloud":"p2p";
                if("p2p".equals(mode)&&!PocoSession.enabled(a))return;
                JSONObject b=identity(n,share.isChecked());try{
                    b.put("name",room).put("mode",mode);
                    }catch(JSONException e){
                    return;
                    }
                createDialog.dismiss();
                open(a,"create",b,true,sharePack.isChecked());
            });
        footer.addView(AstraLobbyPanel.actions(a,cancel,create));
        AstraLobbyPanel.show(a,createDialog);
    }
    public static void join(Context c,String code){
        if(!(c instanceof Activity a))return;
        LinearLayout form=column(a);EditText nick=field(a,"Apelido (sem cadastro)",currentNick());form.addView(nick);CheckBox share=share(a);form.addView(share);
        new AlertDialog.Builder(a).setTitle("Entrar na sala "+code).setMessage("Ao solicitar entrada, você autoriza a sincronização automática dos JARs deste anfitrião após aprovação. Mods diferentes serão guardados em backup. Minecraft, Forge, mundos e configurações não serão alterados. Entre somente em salas de pessoas de confiança.")
            .setView(form).setPositiveButton("Entrar e sincronizar mods",(d,w)->{
                String n=nick.getText().toString().trim();if(!n.matches("[A-Za-z0-9_]{1,16}")){
                    message(a,"Apelido inválido.");return;
                    }
                JSONObject b=identity(n,share.isChecked());try{
                    b.put("code",code);
                    }catch(JSONException e){
                    return;
                }
                open(a,"join",b,false);
            }).setNegativeButton("Cancelar",null).show();
    }
    private static void open(Activity a,String op,JSONObject b,boolean owner){
        open(a,op,b,owner,false);}
    private static void open(Activity a,String op,JSONObject b,boolean owner,boolean sharePack){
        async(a,op,b,v->{
            if(v==null)return;
            String code=v.optString("code"),member=v.optString("member");
            if(!code.matches("[0-9]{5}")||!member.matches("[0-9a-f]{48}")){
                message(a,"O serviço não retornou um código de sala válido.");return;
                }
            Room r=new Room(code,member,v.optString("id"),owner);remember(a,r);
            if (!owner) prefs(a).edit().putString("modsConsentMember", member).apply();
            new Screen(a,r).show();
            if(owner&&sharePack)PocoLobbyPack.publish(a,r.code,r.member);},false);
    }
    public static void resumeOrCreate(Context c){
        if(!(c instanceof Activity a))return;Room r=saved(a);if(r==null)create(a);else new Screen(a,r).show();}
    private static Bitmap skinBitmap(String encoded){
        try{
            if(encoded==null||encoded.isEmpty()||encoded.length()>24000)return null;
            byte[] b=Base64.decode(encoded,Base64.DEFAULT);
            BitmapFactory.Options o=new BitmapFactory.Options();o.inJustDecodeBounds=true;BitmapFactory.decodeByteArray(b,0,b.length,o);
            if(o.outWidth!=64||(o.outHeight!=32&&o.outHeight!=64))return null;
            return BitmapFactory.decodeByteArray(b,0,b.length);
        }catch(Exception ignored){
            return null;
            }
    }
    private static Bitmap head(String encoded){
        Bitmap b=skinBitmap(encoded);if(b==null)return null;
        Bitmap h=Bitmap.createBitmap(8,8,Bitmap.Config.ARGB_8888);Canvas c=new Canvas(h);
        c.drawBitmap(b,new Rect(8,8,16,16),new Rect(0,0,8,8),null);
        c.drawBitmap(b,new Rect(40,8,48,16),new Rect(0,0,8,8),null);b.recycle();
        Bitmap scaled=Bitmap.createScaledBitmap(h,64,64,false);h.recycle();return scaled;
    }
    public static boolean hasPeerSkins(){
        return peerSkins.length()>0;}
    public static void clearPeerSkins(){
        peerSkins=new JSONArray();activeHost=null;voiceLaunch=null;nativePublished="";nativePublishing="";heartbeatGeneration++;}
    public static void showGameLobby(Activity a){
        String code=a.getIntent().getStringExtra("POCO_LOBBY_CODE"),member=a.getIntent().getStringExtra("POCO_LOBBY_MEMBER");
        if(code==null||member==null){
            message(a,"Este mundo foi aberto sem sala de espera.");return;
            }
        new Screen(a,new Room(code,member,"",true),true).show();
    }
    public static void addPeerSkins(YggdrasilServer server,String own){
        JSONArray list=peerSkins;
        for(int i=0;i<list.length();i++){
            JSONObject p=list.optJSONObject(i);if(p==null||!p.optBoolean("approved"))continue;
            String name=p.optString("nick");if(!name.matches("[A-Za-z0-9_]{1,16}")||name.equalsIgnoreCase(own))continue;
            Bitmap b=skinBitmap(p.optString("skin"));if(b==null)continue;
            try{
                Texture texture=Texture.loadTexture(b);
                Skin.LoadedSkin skin=new Skin.LoadedSkin(p.optBoolean("slim")?TextureModel.ALEX:TextureModel.STEVE,texture,null);
                server.addCharacter(new YggdrasilServer.Character(OfflineAccountFactory.getUUIDFromUserName(name),name,skin));
            }catch(Exception ignored){}
        }
    }
    static void attachVoice(Bundle b){
        Room r=voiceLaunch;
        if(r!=null){
            b.putString("POCO_VOICE_CODE",r.code);b.putString("POCO_VOICE_MEMBER",r.member);}
    }
    static void clearVoiceLaunch(){
        voiceLaunch=null;}
    public static void attachHost(Bundle b){
        Room r=activeHost;if(r!=null){
        b.putString("POCO_LOBBY_CODE",r.code);b.putString("POCO_LOBBY_MEMBER",r.member);
    }
    }
    public static void publishNative(Activity a,String nativeCode){
        String code=a.getIntent().getStringExtra("POCO_LOBBY_CODE"),member=a.getIntent().getStringExtra("POCO_LOBBY_MEMBER");
        if(code==null||member==null||nativeCode==null||nativeCode.isEmpty())return;
        if(nativeCode.equals(nativePublished)||nativeCode.equals(nativePublishing))return;
        long generation=++heartbeatGeneration;
        nativePublished="";nativePublishing=nativeCode;
        Room r=new Room(code,member,"",true);
        publishAttempt(a,r,nativeCode,generation,0);
    }
    private static boolean currentHost(Activity a,long generation){
        return alive(a)&&generation==heartbeatGeneration
            &&Terracotta.stateProperty().get() instanceof TerracottaState.HostOK;
    }
    private static void publishAttempt(Activity a,Room r,String nativeCode,long generation,int failures){
        if(!currentHost(a,generation)) {
            if(generation==heartbeatGeneration)nativePublishing="";return;}
        JSONObject b=auth(r);try{
            b.put("target",nativeCode);}catch(JSONException e){
            nativePublishing="";return;}
        async(a,"publish",b,v->{
            if(generation!=heartbeatGeneration)return;
            if(v==null){
                UI.postDelayed(()->publishAttempt(a,r,nativeCode,generation,failures+1),retryDelay(failures));
                return;
            }
            nativePublishing="";nativePublished=nativeCode;
            message(a,"Sala "+r.code+" pronta para entrar.");
            heartbeat(a,r,nativeCode,generation,0);
        },true);
    }
    private static long retryDelay(int failures){
        return Math.min(60000L,5000L*(1L<<Math.min(4,failures)));
    }
    private static void heartbeat(Activity a,Room r,String nativeCode,long generation,int failures){
        UI.postDelayed(()->{
            if(!currentHost(a,generation)||!nativeCode.equals(nativePublished)){
                if(generation==heartbeatGeneration){
                    nativePublished="";nativePublishing="";}
                return;
            }
            async(a,"state",auth(r),v->{
                if(generation!=heartbeatGeneration)return;
                heartbeat(a,r,nativeCode,generation,v==null?Math.min(5,failures+1):0);
            },true);
        },failures==0?30000:retryDelay(failures-1));
    }
    private static final class Screen {
        final Activity a;Room room;final boolean inGame;final LinearLayout root,players;final TextView title,status;final Button action,ready,syncPack,copyCode;AlertDialog dialog;
        JSONObject last;boolean busy;boolean stopped;boolean autoAttempted;boolean modsSynced;String mode="";
        final Runnable tick=this::refresh;
        Screen(Activity a,Room r){
            this(a,r,false);}
        Screen(Activity a,Room r,boolean inGame){
            this.a=a;room=r;this.inGame=inGame;root=AstraLobbyPanel.column(a);title=AstraLobbyPanel.text(a,"",24,true);root.addView(title);
            status=AstraLobbyPanel.text(a,"",13,false);root.addView(status);players=new LinearLayout(a);players.setOrientation(LinearLayout.VERTICAL);root.addView(players);
            action=button("Entrar no mundo",this::enter);AstraLobbyPanel.add(root,action,a);if(inGame)action.setVisibility(View.GONE);
            syncPack=button(room.owner?"Disponibilizar mods":"Sincronizar mods",this::syncPack);
            syncPack.setEnabled(false);AstraLobbyPanel.add(root,syncPack,a);if(inGame)syncPack.setVisibility(View.GONE);
            AstraLobbyPanel.add(root,button("Astra Host Voice",this::voiceOptions),a);
            AstraLobbyPanel.add(root, button("Friends Online", () -> AstraFriendsOnline.show(a, room.code, room.member)), a);
            ready=button("Pronto",()->change("ready",obj("ready",true)));ready.setEnabled(false);action.setEnabled(false);
            copyCode=button("Copiar código",()->{
                ClipboardManager m=(ClipboardManager)a.getSystemService(Context.CLIPBOARD_SERVICE);m.setPrimaryClip(ClipData.newPlainText("Sala",room.code));message(a,"Código copiado.");});
            AstraLobbyPanel.add(root, button("Astra Friends", () -> AstraFriends.show(a, () -> copyCode.performClick())), a);
        }
        void voiceOptions(){
            SharedPreferences prefs=a.getSharedPreferences("astra_host_voice_v1",Context.MODE_PRIVATE);
            CheckBox enabled=new CheckBox(a);
            enabled.setText("Habilitar controle HOST no jogo");
            enabled.setChecked(prefs.getBoolean("enabled",false));
            LinearLayout body=new LinearLayout(a);body.setOrientation(LinearLayout.VERTICAL);
            int pad=AstraLobbyPanel.dp(a,16);body.setPadding(pad,0,pad,0);
            TextView info=new TextView(a);
            info.setText("Segure HOST para falar quando o relay privado estiver conectado. Salas P2P e Cloud usam o mesmo relay de voz; UDP direto não está disponível. Use VOZ para filtros, volume e silenciamento. Nenhum microfone será ativado aqui.");
            body.addView(info);body.addView(enabled);
            new AlertDialog.Builder(a).setTitle("Astra Host Voice").setView(body)
                .setNegativeButton("Cancelar",null).setPositiveButton("Salvar",(d,w)->prefs.edit().putBoolean("enabled",enabled.isChecked()).apply()).show();
        }
        Button button(String text,Runnable r){
            return AstraLobbyPanel.button(a,text,"Entrar no mundo".equals(text)||"Pronto".equals(text),r);}
        void show(){
            LinearLayout footer=AstraLobbyPanel.column(a);
            footer.addView(AstraLobbyPanel.actions(a,ready,copyCode));
            dialog=AstraLobbyPanel.create(a,"Sala de espera","MULTIJOGADOR  /  SUA SESSÃO",root,footer);
            Button back=AstraLobbyPanel.button(a,"Voltar ao menu",false,dialog::dismiss);
            Button exit=AstraLobbyPanel.button(a,inGame?"Fechar":"Sair da sala",false,()->{
                if(!inGame)leave();
                dialog.dismiss();
            });
            AstraLobbyPanel.add(footer,AstraLobbyPanel.actions(a,back,exit),a);
            dialog.setOnDismissListener(d->{
                stopped=true;UI.removeCallbacks(tick);});
            AstraLobbyPanel.show(a,dialog);refresh();
        }
        void refresh(){
            if(stopped||!alive(a)||busy)return;busy=true;
            async(a,"state",auth(room),v->{
                busy=false;if(stopped)return;if(v!=null)render(v);else status.setText("Conexão indisponível. Tentando novamente…");UI.postDelayed(tick,8000);},true);
        }
        void change(String op,JSONObject extras){
            JSONObject b=auth(room);
            try{
                Iterator<String> keys=extras.keys();while(keys.hasNext()){
                String k=keys.next();b.put(k,extras.get(k));}}catch(JSONException e){
                return;
                }
            async(a,op,b,v->{
                if(v!=null&&!stopped)render(v);},false);
        }
        void render(JSONObject v){
            last=v;players.removeAllViews();title.setText("Código: "+room.code);
            if(!v.optBoolean("approved")){
                status.setText("Aguardando aprovação do anfitrião…");action.setEnabled(false);ready.setEnabled(false);syncPack.setEnabled(false);return;
                }
            boolean serverOwner = v.optBoolean("owner");
            String selfId = v.optString("selfId", room.id);
            if (serverOwner != room.owner || !selfId.equals(room.id)) {
                room = new Room(room.code, room.member, selfId, serverOwner);
                if (!inGame) remember(a, room);
            }
            String ownerId = v.optString("ownerId");
            if (!ownerId.isEmpty() && !room.owner) {
                String previous = prefs(a).getString("modsConsentOwner", "");
                if (!previous.isEmpty() && !previous.equals(ownerId)) {
                    prefs(a).edit().remove("modsConsentMember").apply();
                    modsSynced = false;
                    autoAttempted = false;
                }
                prefs(a).edit().putString("modsConsentOwner", ownerId).apply();
            }
            mode=v.optString("mode");
            title.setText(v.optString("name")+"  •  "+room.code);
            long expiry=v.optLong("expiresAt",0);
            String lifetime=expiry>System.currentTimeMillis()?" | Convite até "+java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT,java.text.DateFormat.SHORT).format(new java.util.Date(expiry)):"";
            status.setText(("p2p".equals(mode)?"P2P — LAN virtual":"Servidor dedicado")+" | "+("world".equals(v.optString("phase"))?"Mundo publicado":"Aguardando mundo")+lifetime);
            JSONArray list=v.optJSONArray("players");if(list==null)list=new JSONArray();
            for(int i=0;i<list.length();i++){
                JSONObject p=list.optJSONObject(i);if(p==null)continue;
                LinearLayout row=new LinearLayout(a);row.setOrientation(LinearLayout.HORIZONTAL);row.setGravity(android.view.Gravity.CENTER_VERTICAL);
                ImageView img=new ImageView(a);Bitmap h=head(p.optString("skin"));if(h!=null)img.setImageBitmap(h);else img.setImageResource(android.R.drawable.ic_menu_myplaces);
                int dp=(int)(40*a.getResources().getDisplayMetrics().density);row.addView(img,new LinearLayout.LayoutParams(dp,dp));
                TextView text=AstraLobbyPanel.text(a,"",14,true);text.setText("  "+p.optString("nick")+" — "+(p.optBoolean("owner")?"Anfitrião":!p.optBoolean("approved")?"Aguardando aprovação":p.optBoolean("ready")?"Pronto":"Na sala")+(p.optBoolean("online")?"":" (ausente)"));
                row.addView(text,new LinearLayout.LayoutParams(0,-2,1));
                if(room.owner&&!p.optBoolean("owner")&&!p.optBoolean("approved")){
                    String id=p.optString("id");row.addView(button("Aceitar",()->change("approve",obj("id",id,"allow",true))));row.addView(button("Recusar",()->change("approve",obj("id",id,"allow",false))));
                }
                String nick = p.optString("nick");
                if (p.optBoolean("approved") && !p.optString("id").equals(room.id) && nick.matches("[A-Za-z0-9_]{1,16}")) {
                    Button favorite = button(AstraFriends.contains(a, nick) ? "★" : "☆", () -> {
                        AstraFriends.toggle(a, nick);
                        render(v);
                    });
                    favorite.setContentDescription("Favorito local: " + nick);
                    row.addView(favorite);
                }
                AstraLobbyPanel.player(a,row);AstraLobbyPanel.add(players,row,a);
            }
            if(!inGame&&room.owner&&"cloud".equals(mode)){
                players.addView(button("Gerenciar servidor",()->PocoCloudHost.show(a)));
                players.addView(button("Publicar IP do servidor",this::publishAddress));
            }
            boolean canTransfer = "cloud".equals(mode) || (!inGame && "p2p".equals(mode) && "lobby".equals(v.optString("phase")) && v.optString("target").isEmpty());
            JSONObject migration = v.optJSONObject("migration");
            if (canTransfer) {
                if (migration != null && !room.owner && room.id.equals(migration.optString("to"))) {
                    players.addView(button("Aceitar administração da sala", () -> new AlertDialog.Builder(a)
                            .setTitle("Aceitar Host Migration?")
                            .setMessage("cloud".equals(mode) ? "Você administrará a sala; o mundo permanece no servidor dedicado." : "Você poderá abrir um mundo LAN nesta sala. Nenhum mundo ou progresso foi transferido.")
                            .setPositiveButton("Aceitar", (d,w) -> change("migration-accept", obj()))
                            .setNegativeButton("Cancelar", null).show()));
                }
                if (room.owner && ("world".equals(v.optString("phase")) || "p2p".equals(mode))) {
                    if (migration != null) players.addView(button("Cancelar transferência", () -> change("migration-cancel", obj())));
                    else players.addView(button("Host Migration — transferir sala", () -> migrationOffer(v)));
                }
            } else if (room.owner) {
                players.addView(button("Host Migration P2P", () -> new AlertDialog.Builder(a)
                        .setMessage("A transferência do mundo LAN ainda não está disponível. Salve e feche o mundo antes de transferir uma cópia manualmente.")
                        .setPositiveButton("OK", null).show()));
            }
            action.setText(room.owner&&"p2p".equals(mode)?"Abrir mundo LAN":"Entrar no mundo");
            boolean available = v.optBoolean("packAvailable");
            if (!available) modsSynced = false;
            action.setEnabled(room.owner ? (migration == null && !PocoLobbyPack.uploading() && ("p2p".equals(mode)||!v.optString("target").isEmpty())) : modsSynced && available && !v.optString("target").isEmpty());
            ready.setEnabled(room.owner || modsSynced);
            syncPack.setVisibility(!inGame ? View.VISIBLE : View.GONE);
            syncPack.setEnabled(!inGame && (room.owner || available));
            syncPack.setText(room.owner ? (available ? "Atualizar mods" : "Disponibilizar mods") : (available ? (modsSynced ? "Mods sincronizados" : "Sincronizar mods") : "Aguardando mods do anfitrião"));
            if (!inGame && !room.owner && available && !autoAttempted) {
                autoAttempted = true;
                syncGuestMods();
            }
        }
        void migrationOffer(JSONObject state) {
            JSONArray list = state.optJSONArray("players");
            java.util.ArrayList<String> names = new java.util.ArrayList<>();
            java.util.ArrayList<String> ids = new java.util.ArrayList<>();
            if (list != null) {
                for (int i = 0; i < list.length(); i++) {
                    JSONObject p = list.optJSONObject(i);
                    if (p != null && p.optBoolean("approved") && p.optBoolean("online") && !p.optBoolean("owner")) {
                        names.add(p.optString("nick"));
                        ids.add(p.optString("id"));
                    }
                }
            }
            if (ids.isEmpty()) {
                message(a, "Nenhum convidado aprovado e online.");
                return;
            }
            new AlertDialog.Builder(a).setTitle("Escolher novo administrador da sala")
                    .setItems(names.toArray(new String[0]), (d,i) -> new AlertDialog.Builder(a)
                            .setMessage("Oferecer administração a " + names.get(i) + "? " + ("cloud".equals(mode) ? "O servidor dedicado continuará no mesmo endereço." : "Somente a sala de espera será transferida, não o mundo.") + " O convidado precisa aceitar.")
                            .setPositiveButton("Oferecer", (x,w) -> change("migration-offer", obj("id", ids.get(i))))
                            .setNegativeButton("Cancelar", null).show()).show();
        }
        void syncPack(){
            if(last==null||!last.optBoolean("approved")||inGame)return;
            if(room.owner){
                new AlertDialog.Builder(a).setTitle("Compartilhar versão e mods?")
                    .setMessage("Envia somente os JARs da instalação selecionada. Em servidor Cloud, confira se os mods correspondem aos do servidor dedicado. Compartilhe apenas arquivos que você pode redistribuir. Limite de 96 MiB.")
                    .setPositiveButton("Disponibilizar",(d,w)->PocoLobbyPack.publish(a,room.code,room.member)).setNegativeButton("Cancelar",null).show();
            }else if(last.optBoolean("packAvailable")){
                syncGuestMods();
            }
        }
        void syncGuestMods() {
            if (stopped || inGame || room.owner || last == null || !last.optBoolean("approved") || !last.optBoolean("packAvailable")) return;
            if (!room.member.equals(prefs(a).getString("modsConsentMember", ""))) {
                new AlertDialog.Builder(a).setTitle("Sincronizar mods desta sala?")
                    .setMessage("Baixe somente de um anfitrião de confiança. JARs diferentes serão guardados em backup. Minecraft, Forge e mundos permanecem como estão.")
                    .setNegativeButton("Cancelar", null)
                    .setPositiveButton("Autorizar", (d,w) -> {
                        prefs(a).edit().putString("modsConsentMember", room.member).apply();
                        syncGuestMods();
                    }).show();
                return;
            }
            modsSynced = false;
            action.setEnabled(false);
            ready.setEnabled(false);
            PocoLobbyPack.download(a, room.code, room.member, () -> {
                if (!stopped) {
                    modsSynced = true;
                    change("ready", obj("ready", true));
                    refresh();
                }
            });
        }
        void publishAddress(){
            EditText address=field(a,"Servidor:porta",last.optString("target"));
            new AlertDialog.Builder(a).setTitle("Endereço do servidor dedicado").setMessage("Informe o endereço de um Forge já ativo. Isso não inicia nem contrata uma máquina.").setView(address)
                .setPositiveButton("Publicar",(d,w)->{
                    String ip=address.getText().toString().trim();if(!ip.matches("[A-Za-z0-9.\\-:\\[\\]]{1,255}")){
                    message(a,"Endereço inválido.");return;
                }
                change("publish",obj("target",ip));}).setNegativeButton("Cancelar",null).show();
        }
        void enter(){
            if(last==null||last.optJSONObject("migration")!=null)return;
            if("p2p".equals(mode)&&!PocoSession.enabled(a))return;
            JSONArray list=last.optJSONArray("players");peerSkins=list==null?new JSONArray():list;
            String target=last.optString("target");
            if(room.owner&&"p2p".equals(mode)){
                activeHost=room;dialog.dismiss();launchVoiceSession("host","");return;
            }
            if(target.isEmpty())return;
            String launchMode = "cloud".equals(mode) ? "ip" : "code";
            if (room.owner) {
                dialog.dismiss();
                launchVoiceSession(launchMode, target);
                return;
            }
            if (!modsSynced || !last.optBoolean("packAvailable")) return;
            action.setEnabled(false);
            PocoLobbyPack.download(a, room.code, room.member, () -> {
                if (!stopped) {
                    dialog.dismiss();
                    launchVoiceSession(launchMode, target);
                }
            });
        }
        void launchVoiceSession(String mode,String target){
            voiceLaunch=room;
            MainActivity.getInstance().launchPocoSession(mode,target,"");
        }
        void leave(){
            async(a,"leave",auth(room),v->{
                if(v!=null){
                if(!(room.owner&&"cloud".equals(mode)))prefs(a).edit().clear().apply();
                clearPeerSkins();
                message(a,"cloud".equals(mode)?"Você saiu. O servidor dedicado não recebeu comando de desligamento.":"Você saiu da sala.");

            }
            },false);
        }
    }
}
