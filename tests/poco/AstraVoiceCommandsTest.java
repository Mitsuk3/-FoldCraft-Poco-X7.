package com.tungsten.fcl.voice;
import java.util.*;
public class AstraVoiceCommandsTest { static int n; static void check(boolean b,String m){n++;if(!b)throw new AssertionError(m);}
 public static void main(String[] a){
  Map<String,String> o=new HashMap<>(); o.put("key_key.inventory","key.keyboard.i"); o.put("key_key.jojo.stand.summon","key.keyboard.m"); o.put("key_key.jojo.stand.other","key.keyboard.n"); o.put("key_key.hotbar.3","key.keyboard.3"); o.put("key_key.jojo.ability","key.mouse.middle");
  AstraVoiceCommands c=new AstraVoiceCommands(o);
  check(c.match("Abrir inventário").keycode==23,"inv I");
  check(c.match("INVOCAR STAND!").keycode==50,"stand M");
  check(c.match("item três").keycode==4,"item 3");
  check(c.match("slot 9").keycode==10,"slot 9 default");
  check(c.match("pular").keycode==57,"jump");
  check(c.match("usar habilidade").keycode==1001,"ability mouse");
  check(c.match("mudar câmera").keycode==63,"F5");
  check(c.match("oi tudo bem")==null,"no cmd");
  check(c.match("pausar").keycode==1,"esc");
  AstraVoiceCommands none=new AstraVoiceCommands(new HashMap<>());
  check(none.match("invocar stand").keycode==-1,"no stand key");
  check(none.match("inventario").keycode==18,"default E");
  check(c.describe().size()==11,"describe");
  System.out.println("VoiceCommands: "+n+" checks passed");
 }}
