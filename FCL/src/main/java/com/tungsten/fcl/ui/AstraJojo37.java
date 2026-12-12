package com.tungsten.fcl.ui;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;
import androidx.constraintlayout.widget.ConstraintLayout;
import com.tungsten.fcllibrary.component.view.FCLTextView;

/** Scoped native JoJo visual profile. No changes to normal theme or data. */
public final class AstraJojo37 {
    public static final int WHITE=0xFFF7F1FF, MUTED=0xFFCBBADB, GOLD=0xFFFFCE69, VIOLET=0xFFC266F3;
    private AstraJojo37() {}
    public static boolean enabled(Context c){return AstraLayout.isJojo(c);}
    public static int dp(Context c,float n){return Math.round(c.getResources().getDisplayMetrics().density*n);}
    public static GradientDrawable shape(Context c,int kind){
        int[] colors;
        int stroke;
        switch(kind){
            case 1: colors=new int[]{0xFF492065,0xFF21102F,0xFF3E1851};stroke=GOLD;break;
            case 2: colors=new int[]{0xFF4B1D86,0xFF1C1031,0xFF7420A5};stroke=VIOLET;break;
            case 3: colors=new int[]{0xFF10091C,0xFF29113D,0xFF0D0915};stroke=0xFF633485;break;
            default: colors=new int[]{0xFF251633,0xFF14101E};stroke=0xFF70458C;break;
        }
        GradientDrawable d=new GradientDrawable(GradientDrawable.Orientation.TL_BR,colors);
        d.setCornerRadius(dp(c,12));d.setStroke(Math.max(1,dp(c,kind==1?2:1)),stroke);return d;
    }
    public static void panel(View v,int kind){
        if(v==null||!enabled(v.getContext()))return;
        v.setBackgroundTintList(null);v.setBackground(shape(v.getContext(),kind));
    }
    public static void button(View v,boolean primary){
        if(v==null||!enabled(v.getContext()))return;
        Context c=v.getContext();v.setBackgroundTintList(null);
        v.setBackground(new RippleDrawable(ColorStateList.valueOf(0x35FFFFFF),shape(c,primary?1:2),null));
        if(v instanceof TextView){
            TextView t=(TextView)v;
            t.setTextColor(new ColorStateList(new int[][]{{-android.R.attr.state_enabled},{}},new int[]{0xFF91829E,primary?GOLD:WHITE}));
        }
    }
    public static void choice(CompoundButton v){
        if(!enabled(v.getContext()))return;
        Context c=v.getContext();StateListDrawable d=new StateListDrawable();
        d.addState(new int[]{android.R.attr.state_checked},shape(c,1));d.addState(new int[]{},shape(c,0));
        v.setBackgroundTintList(null);v.setBackground(d);v.setTextColor(WHITE);
        v.setButtonTintList(new ColorStateList(new int[][]{{android.R.attr.state_checked},{}},new int[]{GOLD,MUTED}));
    }
    public static void label(TextView t,boolean bold){
        if(t==null)return;
        if(t instanceof FCLTextView){FCLTextView f=(FCLTextView)t;f.setAutoTint(false);f.setUseThemeColor(false);}
        t.setTextColor(bold?WHITE:MUTED);
        if(bold)t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
    }
    public static TextView heading(Context c,String title,int sp){
        TextView t=new TextView(c);t.setText(title);t.setTextSize(sp);label(t,true);
        t.setPadding(dp(c,10),dp(c,7),dp(c,10),dp(c,7));return t;
    }
    public static TextView description(Context c,String value){
        TextView t=heading(c,value,12);label(t,false);return t;
    }
    public static void textTree(View v){
        if(v instanceof TextView && !(v instanceof EditText))label((TextView)v,false);
        if(v instanceof ViewGroup && !(v instanceof androidx.recyclerview.widget.RecyclerView) && !(v instanceof android.widget.AdapterView)){
            ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++)textTree(g.getChildAt(i));
        }
    }
    public static void row(View v,boolean selected){
        if(!enabled(v.getContext()))return;panel(v,selected?1:0);
    }
    /** Existing left utility panel moves right; constraints remain proportional at custom DPI. */
    public static void rightSidebar(View sidebar,View main){
        if(!(sidebar.getLayoutParams() instanceof ConstraintLayout.LayoutParams)||!(main.getLayoutParams() instanceof ConstraintLayout.LayoutParams))return;
        if(sidebar.getId()==View.NO_ID)sidebar.setId(View.generateViewId());
        if(main.getId()==View.NO_ID)main.setId(View.generateViewId());
        ConstraintLayout.LayoutParams s=(ConstraintLayout.LayoutParams)sidebar.getLayoutParams();
        s.startToStart=ConstraintLayout.LayoutParams.PARENT_ID;s.endToEnd=ConstraintLayout.LayoutParams.PARENT_ID;s.startToEnd=-1;s.endToStart=-1;s.horizontalBias=1f;s.matchConstraintPercentWidth=.28f;
        sidebar.setLayoutParams(s);
        ConstraintLayout.LayoutParams m=(ConstraintLayout.LayoutParams)main.getLayoutParams();
        m.startToStart=ConstraintLayout.LayoutParams.PARENT_ID;m.startToEnd=-1;m.endToEnd=-1;m.endToStart=sidebar.getId();m.horizontalBias=0f;m.matchConstraintDefaultWidth=0;m.matchConstraintPercentWidth=1f;
        m.setMarginStart(0);m.setMarginEnd(dp(main.getContext(),8));main.setLayoutParams(m);
    }
}
