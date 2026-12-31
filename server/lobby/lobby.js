// Account-free, invitation-only lobby. This service carries no game traffic.
const json=(v,s=200)=>Response.json(v,{status:s,headers:{"Cache-Control":"no-store"}});
const token=()=>Array.from(crypto.getRandomValues(new Uint8Array(24)),b=>b.toString(16).padStart(2,"0")).join("");
const validCode=x=>typeof x==="string"&&/^[0-9]{5}$/.test(x);
const validToken=x=>typeof x==="string"&&/^[0-9a-f]{48}$/.test(x);
function skin(s){
 if(s===""||s==null)return "";
 if(typeof s!=="string"||s.length>24000||!/^[A-Za-z0-9+/]+={0,2}$/.test(s))throw Error("skin");
 const b=atob(s);
 if(b.length<33||b.slice(0,8)!=="\x89PNG\r\n\x1a\n"||b.slice(12,16)!=="IHDR")throw Error("png");
 const n=i=>((b.charCodeAt(i)<<24)>>>0)+(b.charCodeAt(i+1)<<16)+(b.charCodeAt(i+2)<<8)+b.charCodeAt(i+3);
 if(n(16)!==64||![32,64].includes(n(20)))throw Error("dimensions");
 return s;
}
function player(b,owner){
 if(typeof b.nick!=="string"||!/^[A-Za-z0-9_]{1,16}$/.test(b.nick))throw Error("nick");
 return {id:token(),key:token(),nick:b.nick,skin:skin(b.skin),slim:b.slim===true,owner,approved:owner,ready:false,last:Date.now()};
}
const publicPlayer=p=>({id:p.id,nick:p.nick,skin:p.skin,slim:p.slim,owner:p.owner,approved:p.approved,ready:p.ready,online:Date.now()-p.last<90000});
// Pacote de mods da sala: até 900 MiB por sala e 2 GiB somados entre salas (guardados em base64, ~1,33x).
// PACK_CHUNK: formato antigo (base64 em JSON). PACK_BIN_CHUNK: formato binário (v0.47+), gerações começam com "b".
const PACK_BIN_CHUNK=1048576,PACK_CHUNK=524288,PACK_MAX=900*1048576,PACK_POOL=2048*1048576,PACK_TTL=21600000,PACK_MODS=1000;
// Qualquer versão do Minecraft; pacotes antigos só trazem "forge".
const PACK_LOADERS=["forge","neoforge","fabric","quilt","cleanroom","legacyfabric","liteloader"];
const packLoader=m=>m.loader?[m.loader,m.loaderVersion]:["forge",m.forge];
export class LobbyDirectory {
 constructor(ctx){this.ctx=ctx;this.sql=ctx.storage.sql;this.sql.exec("CREATE TABLE IF NOT EXISTS rooms(code TEXT PRIMARY KEY, expires INTEGER, data TEXT)");this.sql.exec("CREATE TABLE IF NOT EXISTS limits(k TEXT PRIMARY KEY, expires INTEGER, count INTEGER)");this.sql.exec("CREATE TABLE IF NOT EXISTS packs(code TEXT PRIMARY KEY, owner TEXT, generation TEXT, expires INTEGER, bytes INTEGER, meta TEXT, complete INTEGER)");this.sql.exec("CREATE TABLE IF NOT EXISTS pack_chunks(code TEXT, generation TEXT, idx INTEGER, data TEXT, PRIMARY KEY(code,generation,idx))");this.sql.exec("CREATE TABLE IF NOT EXISTS pack_blobs(code TEXT, generation TEXT, idx INTEGER, data BLOB, PRIMARY KEY(code,generation,idx))");this.sql.exec("CREATE TABLE IF NOT EXISTS friend_users(id TEXT PRIMARY KEY, secret_hash TEXT UNIQUE, nick TEXT, seen INTEGER)");this.sql.exec("CREATE TABLE IF NOT EXISTS friend_codes(invite TEXT PRIMARY KEY, owner TEXT, expires INTEGER)");this.sql.exec("CREATE TABLE IF NOT EXISTS friend_links(a TEXT,b TEXT,PRIMARY KEY(a,b))");this.sql.exec("CREATE TABLE IF NOT EXISTS friend_invites(id TEXT PRIMARY KEY,sender TEXT,recipient TEXT,code TEXT,room_instance TEXT,expires INTEGER)");}
 async fetch(req){
  if(new URL(req.url).pathname==="/v1/lobby/voice")return this.openVoice(req);
  if(req.method!=="POST")return json({error:"method"},405);
  const op=new URL(req.url).pathname.split("/").pop();let b,raw=null;
  if(op==="pack-put-bin"){
   // Corpo binário; a identificação vem no cabeçalho "código.membro.geração.índice"
   const part=(req.headers.get("x-astra-part")||"").split(".");if(part.length!==4||!/^[0-9]{1,6}$/.test(part[3]))return json({error:"part"},400);
   b={code:part[0],member:part[1],generation:part[2],index:Number(part[3])};raw=await req.arrayBuffer();
  }else{try{b=await req.json()}catch{return json({error:"json"},400)}}
  const now=Date.now();
  this.sql.exec("DELETE FROM rooms WHERE expires<?",now);this.sql.exec("DELETE FROM limits WHERE expires<?",now);
  // A limpeza dos pacotes varre as tabelas de pedaços; rodar a cada pedido deixava o envio quadrático.
  if(!this.packCleanAt||now-this.packCleanAt>=30000){this.packCleanAt=now;
  this.sql.exec("DELETE FROM packs WHERE expires<? OR code NOT IN (SELECT code FROM rooms)",now);this.sql.exec("DELETE FROM pack_chunks WHERE NOT EXISTS (SELECT 1 FROM packs WHERE packs.code=pack_chunks.code AND packs.generation=pack_chunks.generation)");this.sql.exec("DELETE FROM pack_blobs WHERE NOT EXISTS (SELECT 1 FROM packs WHERE packs.code=pack_blobs.code AND packs.generation=pack_blobs.generation)");}
  if(op==="create"||op==="join"){
   const k=req.headers.get("x-lobby-rate")+"-"+op;
   let v=this.sql.exec("SELECT count,expires FROM limits WHERE k=?",k).toArray()[0];
   if(v&&v.count>=(op==="join"?8:3))return json({error:"rate"},429);
   this.sql.exec("INSERT OR REPLACE INTO limits VALUES(?,?,?)",k,v?.expires||now+60000,(v?.count||0)+1);
  }
  try{
   if(op.startsWith("friends-"))return await this.friends(op,b,req,now);
   if(op==="create"){
    if(!["p2p","cloud"].includes(b.mode)||typeof b.name!=="string"||b.name.length<1||b.name.length>48)return json({error:"room"},400);
    if(this.sql.exec("SELECT COUNT(*) AS n FROM rooms").one().n>=200)return json({error:"capacity"},503);
    const p=player(b,true);let code;
    for(let i=0;i<30;i++){const c=String(crypto.getRandomValues(new Uint32Array(1))[0]%100000).padStart(5,"0");if(!this.sql.exec("SELECT code FROM rooms WHERE code=?",c).toArray().length){code=c;break}}
    if(!code)return json({error:"capacity"},503);
    const r={code,name:b.name,mode:b.mode,players:[p],target:"",phase:"lobby",instance:token()};
    this.save(r,now);return json({code,member:p.key,id:p.id});
   }
   if(!validCode(b.code))return json({error:"code"},400);
   const row=this.sql.exec("SELECT data,expires FROM rooms WHERE code=?",b.code).toArray()[0];
   if(!row)return json({error:"unavailable"},404);
   const r=JSON.parse(row.data);
   if(op==="join"){
    // The code grants only a pending request; never access to player list, skins or game address.
    if(r.players.length>=8||r.players.some(p=>p.nick.toLowerCase()===String(b.nick).toLowerCase()))return json({error:"unavailable"},409);
    const p=player(b,false);r.players.push(p);this.save(r,now);return json({code:r.code,member:p.key,id:p.id});
   }
   if(!validToken(b.member))return json({error:"auth"},401);
   const p=r.players.find(p=>p.key===b.member);if(!p)return json({error:"auth"},401);
   p.last=now;
   r.players=r.players.filter(q=>q.owner||q.id===p.id||now-q.last<300000);
   if(op.startsWith("pack-")){if(!p.approved)return json({error:"pending"},403);
    // Partes do pacote não regravam a sala (nem avisam a voz) a cada pedido; no máximo a cada 60 s
    const part=op==="pack-put"||op==="pack-get"||op==="pack-put-bin"||op==="pack-get-bin";
    if(!part||now-(this.packSaved?.get(r.code)||0)>60000){this.save(r,now);(this.packSaved??=new Map()).set(r.code,now);}
    return this.pack(op,b,r,p,now,raw);}
   if(op==="migration-offer"){
    if(!p.owner||!((r.mode==="cloud"&&r.phase==="world")||(r.mode==="p2p"&&r.phase==="lobby"&&!r.target)))return json({error:"auth"},403);
    const q=r.players.find(q=>q.id===b.id&&!q.owner&&q.approved&&now-q.last<90000);
    if(!q)return json({error:"candidate"},409);
    r.migration={from:p.id,to:q.id,expires:now+120000};
   }else if(op==="migration-accept"){
    const offer=r.migration;
    if(!((r.mode==="cloud"&&r.phase==="world")||(r.mode==="p2p"&&r.phase==="lobby"&&!r.target))||!p.approved||!offer||offer.to!==p.id||offer.expires<now)return json({error:"offer"},403);
    const old=r.players.find(q=>q.id===offer.from&&q.owner);
    if(!old)return json({error:"owner"},409);
    // Ownership of lobby only; keep dedicated server address and complete mod package.
    // Incomplete uploads are discarded rather than reassigned.
    this.ctx.storage.transactionSync(()=>{
     this.sql.exec("DELETE FROM packs WHERE code=? AND complete=0",r.code);
     this.sql.exec("DELETE FROM pack_chunks WHERE code=? AND NOT EXISTS (SELECT 1 FROM packs WHERE packs.code=pack_chunks.code AND packs.generation=pack_chunks.generation)",r.code);
     this.sql.exec("DELETE FROM pack_blobs WHERE code=? AND NOT EXISTS (SELECT 1 FROM packs WHERE packs.code=pack_blobs.code AND packs.generation=pack_blobs.generation)",r.code);
     this.sql.exec("UPDATE packs SET owner=? WHERE code=? AND owner=? AND complete=1",p.id,r.code,old.id);
     r.instance ||= old.id;
     old.owner=false;p.owner=true;delete r.migration;
     this.sql.exec("INSERT OR REPLACE INTO rooms VALUES(?,?,?)",r.code,now+(r.mode==="cloud"?1209600000:43200000),JSON.stringify(r));
    });
   }else if(op==="migration-cancel"){
    if(!r.migration||(r.migration.from!==p.id&&r.migration.to!==p.id))return json({error:"offer"},403);
    delete r.migration;
   }else if(op==="approve"){
    if(!p.owner)return json({error:"auth"},403);
    const q=r.players.find(q=>q.id===b.id&&!q.owner);
    if(!q)return json({error:"player"},404);
    if(b.allow===true)q.approved=true;else r.players=r.players.filter(x=>x.id!==q.id);
   }else if(op==="publish"){
    if(!p.owner)return json({error:"auth"},403);
    if(typeof b.target!=="string"||b.target.length<1||b.target.length>1024||/[\x00-\x20\x7f]/.test(b.target))return json({error:"target"},400);
    if(r.migration&&r.migration.expires>now)return json({error:"migration_pending"},409);
    r.target=b.target;r.phase="world";
   }else if(op==="ready"){
    if(!p.approved)return json({error:"pending"},403);p.ready=b.ready===true;
   }else if(op==="leave"){
    if(p.owner&&r.migration&&r.migration.expires>now)return json({error:"migration_pending"},409);
    this.voiceClose(r.code,p.owner&&r.mode==="p2p"?null:p.id);
    if(p.owner&&r.mode==="cloud"){p.last=0;this.save(r,now);return json({ok:true});}
    if(p.owner&&r.migration&&r.migration.expires>now)return json({error:"migration_pending"},409);
    if(p.owner){this.sql.exec("DELETE FROM pack_chunks WHERE code=?",r.code);this.sql.exec("DELETE FROM pack_blobs WHERE code=?",r.code);this.sql.exec("DELETE FROM packs WHERE code=?",r.code);this.sql.exec("DELETE FROM rooms WHERE code=?",r.code);return json({ok:true});}
    r.players=r.players.filter(q=>q.id!==p.id);this.save(r,now);return json({ok:true});
   }else if(op!=="state")return json({error:"route"},404);
   this.save(r,now);
   if(!p.approved)return json({approved:false,phase:"pending"});
   return json({approved:true,owner:p.owner,selfId:p.id,ownerId:r.players.find(q=>q.owner).id,migration:r.migration&&r.migration.expires>now&&(r.migration.to===p.id||r.migration.from===p.id)?r.migration:null,code:r.code,name:r.name,mode:r.mode,phase:r.phase,target:r.target,
     packAvailable:!!this.sql.exec("SELECT code FROM packs WHERE code=? AND owner=? AND complete=1 AND expires>?",r.code,r.players.find(q=>q.owner).id,now).toArray().length,expiresAt:now+(r.mode==="cloud"?(r.phase==="world"?1209600000:259200000):(r.phase==="world"?86400000:43200000)),players:r.players.filter(q=>q.approved||p.owner).map(publicPlayer)});
  }catch{return json({error:"invalid"},400)}
 }

 async friends(op,b,req,now){
  // No public directory, nickname search, location, or messaging. Relationships require a one-use invitation.
  if(!validToken(b.secret))return json({error:"auth"},401);
  const key=Array.from(new Uint8Array(await crypto.subtle.digest("SHA-256",new TextEncoder().encode(b.secret))),v=>v.toString(16).padStart(2,"0")).join("");
  const db=this.sql;
  const rate="friends-"+req.headers.get("x-lobby-rate");
  const counter=db.exec("SELECT count,expires FROM limits WHERE k=?",rate).toArray()[0];
  if(counter&&counter.count>=120)return json({error:"rate"},429);
  db.exec("INSERT OR REPLACE INTO limits VALUES(?,?,?)",rate,counter?.expires||now+60000,(counter?.count||0)+1);
  db.exec("DELETE FROM friend_codes WHERE expires<?",now);
  db.exec("DELETE FROM friend_invites WHERE expires<?",now);
  let me=db.exec("SELECT id,nick FROM friend_users WHERE secret_hash=?",key).toArray()[0];
  if(!me){
   if(op!=="friends-state"||typeof b.nick!=="string"||!/^[A-Za-z0-9_]{1,16}$/.test(b.nick))return json({error:"profile"},403);
   if(db.exec("SELECT COUNT(*) AS n FROM friend_users").one().n>=5000)return json({error:"capacity"},503);
   me={id:token(),nick:b.nick};db.exec("INSERT INTO friend_users VALUES(?,?,?,?)",me.id,key,me.nick,now);
  }
  const linked=(id)=>validToken(id)&&!!db.exec("SELECT a FROM friend_links WHERE a=? AND b=?",me.id,id).toArray().length;
  if(op==="friends-state"){
   if(typeof b.nick==="string"&&/^[A-Za-z0-9_]{1,16}$/.test(b.nick)){me.nick=b.nick;db.exec("UPDATE friend_users SET nick=?,seen=? WHERE id=?",me.nick,now,me.id);}
   else db.exec("UPDATE friend_users SET seen=? WHERE id=?",now,me.id);
   const contacts=db.exec("SELECT u.id,u.nick,u.seen FROM friend_links l JOIN friend_users u ON l.b=u.id WHERE l.a=? ORDER BY u.nick LIMIT 50",me.id).toArray().map(x=>({id:x.id,nick:x.nick,online:now-x.seen<90000}));
   const invitations=db.exec("SELECT i.id,i.sender,i.code,i.room_instance,u.nick FROM friend_invites i JOIN friend_users u ON i.sender=u.id WHERE i.recipient=? AND i.expires>? LIMIT 20",me.id,now).toArray().filter(i=>{const r=this.voiceRoom(i.code);return linked(i.sender)&&r&&(r.instance||r.players.find(p=>p.owner)?.id)===i.room_instance;}).map(i=>({id:i.id,nick:i.nick,code:i.code}));
   return json({contacts,invitations});
  }
  if(op==="friends-code"){
   db.exec("DELETE FROM friend_codes WHERE owner=?",me.id);
   const invite=token();db.exec("INSERT INTO friend_codes VALUES(?,?,?)",invite,me.id,now+300000);return json({invite});
  }
  if(op==="friends-add"){
   if(!validToken(b.invite))return json({error:"invite"},400);
   const row=db.exec("SELECT owner FROM friend_codes WHERE invite=? AND expires>?",b.invite,now).toArray()[0];
   if(!row||row.owner===me.id)return json({error:"invite"},404);
   const count=(id)=>db.exec("SELECT COUNT(*) AS n FROM friend_links WHERE a=?",id).one().n;
   if(count(me.id)>=50||count(row.owner)>=50)return json({error:"capacity"},409);
   this.ctx.storage.transactionSync(()=>{db.exec("DELETE FROM friend_codes WHERE invite=?",b.invite);db.exec("INSERT OR IGNORE INTO friend_links VALUES(?,?)",me.id,row.owner);db.exec("INSERT OR IGNORE INTO friend_links VALUES(?,?)",row.owner,me.id);});
   return json({ok:true});
  }
  if(op==="friends-remove"){
   if(!linked(b.id))return json({error:"contact"},404);
   this.ctx.storage.transactionSync(()=>{db.exec("DELETE FROM friend_links WHERE (a=? AND b=?) OR (a=? AND b=?)",me.id,b.id,b.id,me.id);db.exec("DELETE FROM friend_invites WHERE (sender=? AND recipient=?) OR (sender=? AND recipient=?)",me.id,b.id,b.id,me.id);});
   return json({ok:true});
  }
  if(op==="friends-invite"){
   if(!linked(b.id)||!validCode(b.code)||!validToken(b.member))return json({error:"auth"},403);
   const room=this.voiceRoom(b.code);
   if(!room||!room.players.some(p=>p.key===b.member&&p.owner&&p.approved))return json({error:"room"},403);
   const target=db.exec("SELECT seen FROM friend_users WHERE id=?",b.id).toArray()[0];
   if(!target||now-target.seen>=90000)return json({error:"offline"},409);
   if(db.exec("SELECT COUNT(*) AS n FROM friend_invites WHERE recipient=?",b.id).one().n>=20)return json({error:"capacity"},409);
   db.exec("DELETE FROM friend_invites WHERE sender=? AND recipient=?",me.id,b.id);
   db.exec("INSERT INTO friend_invites VALUES(?,?,?,?,?,?)",token(),me.id,b.id,room.code,room.instance||room.players.find(p=>p.owner).id,now+120000);return json({ok:true});
  }
  if(op==="friends-dismiss"){
   if(!validToken(b.id))return json({error:"invite"},400);
   db.exec("DELETE FROM friend_invites WHERE id=? AND recipient=?",b.id,me.id);return json({ok:true});
  }
  return json({error:"route"},404);
 }
 openVoice(req){
  const u=new URL(req.url),code=u.searchParams.get("code"),member=(req.headers.get("Authorization")||"").replace(/^Bearer /,"");
  if(req.method!=="GET"||req.headers.get("Upgrade")?.toLowerCase()!=="websocket")return json({error:"upgrade"},426);
  if(!validCode(code)||!validToken(member))return json({error:"auth"},401);
  const r=this.voiceRoom(code),p=r?.players.find(p=>p.key===member&&p.approved);
  if(!p)return json({error:"auth"},403);
  const owner=r.instance||r.players.find(p=>p.owner)?.id;if(!owner)return json({error:"room"},403);
  for(const ws of this.ctx.getWebSockets("v"+code)){
   const a=ws.deserializeAttachment();if(a?.id===p.id){try{ws.close(1008,"replaced")}catch{}}
  }
  const pair=new WebSocketPair(),client=pair[0],server=pair[1];
  this.ctx.acceptWebSocket(server,["v"+code]);server.serializeAttachment({code,id:p.id,owner});
  p.last=Date.now();this.save(r,p.last);
  return new Response(null,{status:101,webSocket:client});
 }
 voiceRoom(code){
  const row=this.sql.exec("SELECT data,expires FROM rooms WHERE code=?",code).toArray()[0];
  return row&&row.expires>Date.now()?JSON.parse(row.data):null;
 }
 voiceSockets(r){
  const owner=r.instance||r.players.find(p=>p.owner)?.id,out=[];
  for(const ws of this.ctx.getWebSockets("v"+r.code)){
   const a=ws.deserializeAttachment(),p=r.players.find(p=>p.id===a?.id&&p.approved);
   if(!p||a.owner!==owner||Date.now()-p.last>300000){try{ws.close(1008,"membership ended")}catch{};continue}
   if(ws.readyState===1)out.push({ws,p});
  }
  return out;
 }
 voiceRoster(r){
  const sockets=this.voiceSockets(r);
  for(const {ws,p} of sockets){
   const peers=sockets.filter(q=>q.p.id!==p.id).map(q=>({id:q.p.id,nick:q.p.nick}));
   try{ws.send(JSON.stringify({type:"members",peers}))}catch{}
  }
 }
 voiceClose(code,id){
  for(const ws of this.ctx.getWebSockets("v"+code)){
   if(!id||ws.deserializeAttachment()?.id===id)try{ws.close(1008,"left room")}catch{}
  }
 }
 webSocketMessage(ws,msg){
  const a=ws.deserializeAttachment();if(!a||!validCode(a.code)||!validToken(a.id)){ws.close(1008,"auth");return}
  const r=this.voiceRoom(a.code),p=r?.players.find(p=>p.id===a.id&&p.approved);
  if(!p||(r.instance||r.players.find(p=>p.owner)?.id)!==a.owner||Date.now()-p.last>300000){ws.close(1008,"membership ended");return}
  this.voiceRates??=new WeakMap();
  const now=Date.now();let rate=this.voiceRates.get(ws);
  if(!rate||now-rate.t>=1000){rate={t:now,n:0};this.voiceRates.set(ws,rate)}
  if(++rate.n>65){ws.close(1008,"rate");return}
  if(typeof msg==="string"){
   if(msg!=="ping"){ws.close(1008,"protocol");return}
   p.last=now;this.save(r,now);return;
  }
  if(!(msg instanceof ArrayBuffer)||msg.byteLength<1||msg.byteLength>1275){ws.close(1008,"frame");return}
  const output=new Uint8Array(48+msg.byteLength);
  output.set(new TextEncoder().encode(p.id));output.set(new Uint8Array(msg),48);
  for(const q of this.voiceSockets(r))if(q.p.id!==p.id){try{q.ws.send(output.buffer)}catch{}}
 }
 webSocketClose(ws,code,reason,clean){
  const a=ws.deserializeAttachment();try{ws.close(code===1006?1011:code,"closed")}catch{}
  if(a){const r=this.voiceRoom(a.code);if(r)this.voiceRoster(r);}
 }
 webSocketError(ws){try{ws.close(1011,"connection error")}catch{}}
 pack(op,b,r,p,now,raw){
  let pack=this.sql.exec("SELECT * FROM packs WHERE code=? AND owner=?",r.code,r.players.find(q=>q.owner).id).toArray()[0];
  if(op==="pack-begin"){
   if(!p.owner)return json({error:"auth"},403);const m=b.manifest;
   if(!m||typeof m!=="object")return json({error:"manifest"},400);const [loader,loaderVersion]=packLoader(m);
   if(typeof m.minecraft!=="string"||!/^[0-9A-Za-z._+\- ]{1,40}$/.test(m.minecraft)||!PACK_LOADERS.includes(loader)||typeof loaderVersion!=="string"||!/^[0-9A-Za-z._+\-]{1,64}$/.test(loaderVersion)||!Number.isInteger(m.bytes)||m.bytes<1||m.bytes>PACK_MAX||!/^([0-9a-f]{64})$/.test(m.sha256)||!Array.isArray(m.mods)||m.mods.length>PACK_MODS||JSON.stringify(m).length>400000)return json({error:"manifest"},400);
   const total=this.sql.exec("SELECT COALESCE(SUM(bytes),0) AS n FROM packs WHERE code<>?",r.code).one().n;if(total+m.bytes>PACK_POOL)return json({error:"capacity"},503);
   this.sql.exec("DELETE FROM pack_chunks WHERE code=?",r.code);this.sql.exec("DELETE FROM pack_blobs WHERE code=?",r.code);
   const binary=b.binary===true;let generation=(binary?"b":"")+token();this.sql.exec("INSERT OR REPLACE INTO packs VALUES(?,?,?,?,?,?,0)",r.code,p.id,generation,now+PACK_TTL,m.bytes,JSON.stringify(m));return json({generation,chunk:binary?PACK_BIN_CHUNK:PACK_CHUNK,binary});
  }
  if(!pack)return json({error:"pack_missing"},404);
  const binary=pack.generation.startsWith("b"),chunk=binary?PACK_BIN_CHUNK:PACK_CHUNK;
  if(op==="pack-info"){if(!pack.complete)return json({error:"pack_pending"},409);return json({generation:pack.generation,chunk,binary,binaryGet:true,manifest:JSON.parse(pack.meta)});}
  if(b.generation!==pack.generation)return json({error:"pack_changed"},409);
  const count=Math.ceil(pack.bytes/chunk);
  if(op==="pack-put-bin"){if(!p.owner||pack.complete||!binary)return json({error:"auth"},403);if(!Number.isInteger(b.index)||b.index<0||b.index>=count||!raw)return json({error:"chunk"},400);if(raw.byteLength!==Math.min(chunk,pack.bytes-b.index*chunk))return json({error:"size"},400);this.sql.exec("INSERT OR REPLACE INTO pack_blobs VALUES(?,?,?,?)",r.code,pack.generation,b.index,raw);return json({ok:true});}
  if(op==="pack-get-bin"){if(!pack.complete||!Number.isInteger(b.index)||b.index<0||b.index>=count)return json({error:"chunk"},400);
   if(binary){const part=this.sql.exec("SELECT data FROM pack_blobs WHERE code=? AND generation=? AND idx=?",r.code,pack.generation,b.index).toArray()[0];return part?new Response(part.data,{headers:{"Content-Type":"application/octet-stream","Cache-Control":"no-store"}}):json({error:"missing"},404);}
   const part=this.sql.exec("SELECT data FROM pack_chunks WHERE code=? AND generation=? AND idx=?",r.code,pack.generation,b.index).toArray()[0];if(!part)return json({error:"missing"},404);
   const text=atob(part.data),bytes=new Uint8Array(text.length);for(let i=0;i<text.length;i++)bytes[i]=text.charCodeAt(i);
   return new Response(bytes,{headers:{"Content-Type":"application/octet-stream","Cache-Control":"no-store"}});}
  if(op==="pack-put"){if(!p.owner||pack.complete||binary)return json({error:"auth"},403);if(!Number.isInteger(b.index)||b.index<0||b.index>=count||typeof b.data!=="string"||b.data.length>700000||!/^[A-Za-z0-9+/]+={0,2}$/.test(b.data))return json({error:"chunk"},400);const expected=Math.min(PACK_CHUNK,pack.bytes-b.index*PACK_CHUNK);if(atob(b.data).length!==expected)return json({error:"size"},400);this.sql.exec("INSERT OR REPLACE INTO pack_chunks VALUES(?,?,?,?)",r.code,pack.generation,b.index,b.data);return json({ok:true});}
  if(op==="pack-finish"){if(!p.owner)return json({error:"auth"},403);if(this.sql.exec(binary?"SELECT COUNT(*) AS n FROM pack_blobs WHERE code=? AND generation=?":"SELECT COUNT(*) AS n FROM pack_chunks WHERE code=? AND generation=?",r.code,pack.generation).one().n!==count)return json({error:"incomplete"},409);this.sql.exec("UPDATE packs SET complete=1,expires=? WHERE code=?",now+PACK_TTL,r.code);return json({ok:true});}
  if(op==="pack-get"){if(binary)return json({error:"update"},409);if(!pack.complete||!Number.isInteger(b.index)||b.index<0||b.index>=count)return json({error:"chunk"},400);const part=this.sql.exec("SELECT data FROM pack_chunks WHERE code=? AND generation=? AND idx=?",r.code,pack.generation,b.index).toArray()[0];return part?json({data:part.data}):json({error:"missing"},404);}
  return json({error:"route"},404);
 }
 save(r,now){this.sql.exec("INSERT OR REPLACE INTO rooms VALUES(?,?,?)",r.code,now+(r.mode==="cloud"?(r.phase==="world"?1209600000:259200000):(r.phase==="world"?86400000:43200000)),JSON.stringify(r));this.voiceRoster(r);}
}
export default {async fetch(req,env){
 const u=new URL(req.url);
 if(u.pathname==="/v1/lobby/voice"){
  if(req.method!=="GET"||req.headers.get("Upgrade")?.toLowerCase()!=="websocket")return json({error:"upgrade"},426);
  if(!validCode(u.searchParams.get("code"))||!validToken((req.headers.get("Authorization")||"").replace(/^Bearer /,"")))return json({error:"auth"},401);
  return env.LOBBIES.get(env.LOBBIES.idFromName("directory-v1")).fetch(req);
 }
 if(u.pathname==="/health")return json({service:"foldcraft-lobby",protocol:2,packMaxBytes:PACK_MAX,packAnyVersion:true,packBinary:true,voiceRelay:true,roomLifetime:{waitingP2pSeconds:43200,waitingCloudSeconds:259200,p2pSeconds:86400,cloudSeconds:1209600}});
 if(req.method!=="POST"||!/^\/v1\/lobby\/(create|join|state|approve|publish|ready|leave|migration-offer|migration-accept|migration-cancel|friends-state|friends-code|friends-add|friends-remove|friends-invite|friends-dismiss|pack-begin|pack-put|pack-put-bin|pack-finish|pack-info|pack-get|pack-get-bin)$/.test(u.pathname))return json({error:"route"},404);
 const limit=u.pathname.endsWith("/pack-put-bin")?1048576:u.pathname.endsWith("/pack-put")?720000:u.pathname.endsWith("/pack-begin")?450000:28000;const length=Number(req.headers.get("content-length")||0);if(length>limit)return json({error:"size"},413);
 const reader=req.body?.getReader();if(!reader)return json({error:"body"},400);
 let size=0,parts=[];while(true){let {done,value}=await reader.read();if(done)break;size+=value.length;if(size>limit){await reader.cancel();return json({error:"size"},413)}parts.push(value)}
 let bytes=new Uint8Array(size),at=0;for(const p of parts){bytes.set(p,at);at+=p.length}
 const ip=req.headers.get("CF-Connecting-IP")||"unknown";
 const digest=await crypto.subtle.digest("SHA-256",new TextEncoder().encode(ip+"|"+Math.floor(Date.now()/86400000)));
 const rate=Array.from(new Uint8Array(digest),b=>b.toString(16).padStart(2,"0")).join("");
 const headers={"content-type":u.pathname.endsWith("/pack-put-bin")?"application/octet-stream":"application/json","x-lobby-rate":rate};
 if(u.pathname.endsWith("/pack-put-bin"))headers["x-astra-part"]=(req.headers.get("x-astra-part")||"").slice(0,200);
 return env.LOBBIES.get(env.LOBBIES.idFromName("directory-v1")).fetch(new Request(req.url,{method:"POST",headers,body:bytes}));
}};