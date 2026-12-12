package com.tungsten.fcl.ui.multiplayer;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Native, responsive version of the two ASTRA landscape reference screens. */
final class AstraLobby36 {
    static final int WHITE=0xFFF6F2FF, MUTED=0xFFC0B9D9, VIOLET=0xFFAD6BFF;
    private AstraLobby36() {}
    static int dp(Activity a,float n){return AstraLobbyPanel.dp(a,n);}
    static GradientDrawable background(Activity a,int[] colors,int border){
        GradientDrawable g=new GradientDrawable(GradientDrawable.Orientation.TL_BR,colors);
        g.setCornerRadius(dp(a,14));g.setStroke(Math.max(1,dp(a,1)),border);return g;
    }
    static LinearLayout column(Activity a){return AstraLobbyPanel.column(a);}
    static LinearLayout card(Activity a,boolean glow){
        LinearLayout l=column(a);int pad=dp(a,10);l.setPadding(pad,pad,pad,pad);
        l.setBackground(background(a,glow?new int[]{0xFF252052,0xFF101629,0xFF30164D}:new int[]{0xFF1A1B30,0xFF10111E},glow?VIOLET:0xFF494466));
        return l;
    }
    static TextView text(Activity a,String value,int size,boolean bold){
        TextView t=AstraLobbyPanel.text(a,value,size,bold);t.setTextColor(bold?WHITE:MUTED);return t;
    }
    static Button button(Activity a,String value,boolean primary,Runnable run){
        Button b=AstraLobbyPanel.button(a,value,primary,run);
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x35FFFFFF),
            background(a,primary?new int[]{0xFF9A39E9,0xFF5220B5}:new int[]{0xFF272840,0xFF171828},primary?VIOLET:0xFF666185),null));
        b.setTextSize(13);return b;
    }
    static void add(Activity a,LinearLayout parent,View child){AstraLobbyPanel.add(parent,child,a);}
    static LinearLayout row(Activity a,View... views){return AstraLobbyPanel.actions(a,views);}
    static boolean wide(Activity a){
        int w=a.getWindow().getDecorView().getWidth(),h=a.getWindow().getDecorView().getHeight();
        if(w<=0||h<=0){w=a.getResources().getDisplayMetrics().widthPixels;h=a.getResources().getDisplayMetrics().heightPixels;}
        return w>h&&w>=dp(a,680);
    }
    static void panels(Activity a,LinearLayout parent,LinearLayout left,LinearLayout center,LinearLayout right){
        if(!wide(a)){add(a,parent,center);add(a,parent,left);add(a,parent,right);return;}
        LinearLayout row=new LinearLayout(a);row.setGravity(Gravity.TOP);row.setOrientation(LinearLayout.HORIZONTAL);
        View[] children={left,center,right};float[] weights={1f,1.75f,1f};
        for(int i=0;i<3;i++){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,weights[i]);if(i>0)lp.leftMargin=dp(a,8);row.addView(children[i],lp);}
        parent.addView(row,new LinearLayout.LayoutParams(-1,-2));
    }
    static AlertDialog dialog(Activity a,String title,String subtitle,LinearLayout content){
        LinearLayout shell=column(a);int pad=dp(a,10);shell.setPadding(pad,pad,pad,pad);
        shell.setBackground(background(a,new int[]{0xFF0D0C19,0xFF21123F,0xFF090D19},0xFF594274));
        LinearLayout top=new LinearLayout(a);top.setGravity(Gravity.CENTER_VERTICAL);
        TextView brand=text(a,"◆ ASTRA",20,true);brand.setTextColor(VIOLET);top.addView(brand);
        LinearLayout heading=column(a);heading.addView(text(a,title,22,true));heading.addView(text(a,subtitle,12,false));
        LinearLayout.LayoutParams hl=new LinearLayout.LayoutParams(0,-2,1);hl.leftMargin=dp(a,14);top.addView(heading,hl);
        shell.addView(top);
        ScrollView scroll=new ScrollView(a);scroll.setFillViewport(false);scroll.addView(content,new ScrollView.LayoutParams(-1,-2));
        shell.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        return new AlertDialog.Builder(a).setView(shell).create();
    }
    static void show(Activity a,AlertDialog d){
        d.show();Window w=d.getWindow();if(w==null)return;
        w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        int x=a.getWindow().getDecorView().getWidth(),y=a.getWindow().getDecorView().getHeight();
        if(x<=0)x=a.getResources().getDisplayMetrics().widthPixels;
        if(y<=0)y=a.getResources().getDisplayMetrics().heightPixels;
        w.setLayout(Math.max(1,x-dp(a,12)),Math.max(1,y-dp(a,12)));
    }
    static void share(Activity a,String code){
        android.content.Intent i=new android.content.Intent(android.content.Intent.ACTION_SEND);
        i.setType("text/plain");i.putExtra(android.content.Intent.EXTRA_TEXT,"Sala Astra: "+code);
        a.startActivity(android.content.Intent.createChooser(i,"Compartilhar código"));
    }
    static TextView code(Activity a,String code){
        TextView t=text(a,code,40,true);t.setGravity(Gravity.CENTER);t.setTypeface(Typeface.MONOSPACE,Typeface.BOLD);t.setLetterSpacing(.12f);return t;
    }
}
