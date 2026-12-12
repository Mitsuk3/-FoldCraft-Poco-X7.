package com.tungsten.fcl.control.view;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.StateListDrawable;
import android.widget.TextView;
import android.view.View;

import com.tungsten.fcl.ui.AstraLayout;

import java.util.Locale;

/** Original pixel bevel artwork; no changes to hit boxes, key events or stored layouts. */
public final class AstraPixelControls {
    private AstraPixelControls() { }

    public static boolean enabled(Context context) {
        return AstraLayout.isJojo(context);
    }

    /** Recognize only explicit, existing action names; do not infer new bindings. */
    public static String icon(String label) {
        if (label == null) return "";
        switch (label.trim().toLowerCase(Locale.ROOT)) {
            case "pri": case "attack": case "atacar": case "ataque": return "sword";
            case "sec": case "defesa": case "defender": case "defend": return "shield";
            case "space": case "jump": case "pular": case "pulo": return "jump";
            case "⚙": case "⚙️": return "gear";
            default: return "";
        }
    }

    public static Drawable tile(boolean pressed, boolean area, boolean locked, String icon) {
        return new Tile(pressed, area, locked, icon);
    }

    /** Keep a drawable per view; repeated joystick motion does not allocate new artwork. */
    public static void applyTile(View view, boolean pressed, boolean area, boolean locked, String icon) {
        Drawable old=view.getBackground();
        if(old instanceof Tile) {
            Tile t=(Tile)old;
            if(t.pressed==pressed&&t.area==area&&t.locked==locked&&t.icon.equals(icon))return;
        }
        view.setBackgroundTintList(null);
        view.setBackground(tile(pressed,area,locked,icon));
    }

    public static boolean skillLabel(String label) {
        if(label==null)return false;
        String n=label.trim().toLowerCase(Locale.ROOT);
        return n.equals("habilidades")||n.equals("habilidade")||n.equals("skills")||n.equals("abilities");
    }

    public static void skillIcon(TextView button, boolean show) {
        if(!show) {
            if(button.getCompoundDrawables()[0] instanceof Glyph)button.setCompoundDrawables(null,null,null,null);
            return;
        }
        Drawable current=button.getCompoundDrawables()[0];
        if(current instanceof Glyph)return;
        Drawable glyph=new Glyph("star");
        int size=Math.max(1,Math.round(button.getResources().getDisplayMetrics().density*12));
        glyph.setBounds(0,0,size,size);button.setCompoundDrawables(glyph,null,null,null);
        button.setCompoundDrawablePadding(2);
        button.setCompoundDrawableTintList(null);
    }

    /** Standard Android buttons use drawable state, including keyboard and touch press. */
    public static void install(TextView button, String icon) {
        if (!enabled(button.getContext())) return;
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_pressed}, tile(true,false,false,""));
        states.addState(new int[]{},tile(false,false,false,""));
        button.setBackgroundTintList(null);
        button.setBackground(states);
        button.setStateListAnimator(null);
        button.setTextColor(0xFFF6F6F6);
        button.setAllCaps(false);
        button.setSingleLine(true);
        button.setMinWidth(0);button.setMinimumWidth(0);
        int padding = Math.round(button.getResources().getDisplayMetrics().density * 3);
        button.setPadding(padding, 0, padding, 0);
        if (!icon.isEmpty()) {
            // Keep text/status labels; a small original pixel glyph accompanies them.
            Drawable glyph = new Glyph(icon);
            int size = Math.round(button.getResources().getDisplayMetrics().density * 13);
            glyph.setBounds(0,0,size,size);
            button.setCompoundDrawables(glyph,null,null,null);
            button.setCompoundDrawablePadding(padding);
            button.setCompoundDrawableTintList(null);
        }
    }

    private static final class Tile extends Drawable {
        private final Paint paint = new Paint();
        private final Path path = new Path();
        private final Path inner = new Path();
        private final boolean pressed, area, locked;
        private final String icon;
        private int opacity = 255;

        Tile(boolean pressed, boolean area, boolean locked, String icon) {
            this.pressed=pressed;this.area=area;this.locked=locked;this.icon=icon;
            paint.setAntiAlias(false);
        }

        private void color(int value) {
            paint.setColor(value);
            paint.setAlpha((value >>> 24) * opacity / 255);
        }

        private static void outline(Path path,float l,float t,float r,float b,float cut) {
            if (r<=l||b<=t) return;
            cut=Math.min(cut,Math.min(r-l,b-t)/3);
            path.moveTo(l+cut,t);path.lineTo(r-cut,t);
            path.lineTo(r-cut,t+cut);path.lineTo(r,t+cut);
            path.lineTo(r,b-cut);path.lineTo(r-cut,b-cut);path.lineTo(r-cut,b);
            path.lineTo(l+cut,b);path.lineTo(l+cut,b-cut);path.lineTo(l,b-cut);
            path.lineTo(l,t+cut);path.lineTo(l+cut,t+cut);path.close();
        }

        private void bevel(Canvas c,float l,float t,float r,float b,float cut,int col) {
            path.reset();outline(path,l,t,r,b,cut);
            color(col);c.drawPath(path,paint);
        }

        private void ring(Canvas c,float w,float h,float inset,float thickness,float cut,int col) {
            path.reset();
            outline(path,inset,inset,w-inset,h-inset,cut);
            inner.reset();outline(inner,inset+thickness,inset+thickness,w-inset-thickness,h-inset-thickness,cut);
            path.addPath(inner);path.setFillType(Path.FillType.EVEN_ODD);
            color(col);c.drawPath(path,paint);path.setFillType(Path.FillType.WINDING);
        }

        @Override public void draw(Canvas c) {
            Rect b=getBounds();
            float w=b.width(),h=b.height();
            if(w<=0||h<=0)return;
            float u=Math.max(0.5f,Math.min(w,h)/32f);
            c.save();c.translate(b.left,b.top);
            ring(c,w,h,0,u,2*u,0xEE191C20);
            ring(c,w,h,u,u,2*u,locked?0xFFFFD56C:(pressed?0xFF62676B:0xFFD1D3D3));
            ring(c,w,h,2*u,u,2*u,pressed?0xD142474B:0xD17F8588);
            bevel(c,3*u,3*u,w-3*u,h-4*u,u,area?0x38666C70:(pressed?0xB834393C:0xA853585B));
            // Bottom/right dark bevel, top/left highlights.
            color(0xA72B2D31);c.drawRect(3*u,h-4*u,w-3*u,h-2*u,paint);
            c.drawRect(w-4*u,3*u,w-2*u,h-4*u,paint);
            color(pressed?0x66535455:0x90F0F2EF);
            c.drawRect(4*u,2*u,w-4*u,3*u,paint);
            c.drawRect(2*u,4*u,3*u,h-4*u,paint);
            if(!icon.isEmpty()){
                float size=Math.min(w,h)*.67f;
                drawGlyph(c,paint,icon,(w-size)/2,(h-size)/2+(pressed?u:0),size,opacity);
            }
            c.restore();
        }
        @Override public void setAlpha(int alpha){opacity=alpha;invalidateSelf();}
        @Override public void setColorFilter(ColorFilter filter){paint.setColorFilter(filter);invalidateSelf();}
        @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
    }

    private static final class Glyph extends Drawable {
        private final Paint paint=new Paint();
        private final String icon;
        private int opacity=255;
        Glyph(String icon){this.icon=icon;paint.setAntiAlias(false);}
        @Override public void draw(Canvas c){
            Rect r=getBounds();float s=Math.min(r.width(),r.height());
            drawGlyph(c,paint,icon,r.left+(r.width()-s)/2,r.top+(r.height()-s)/2,s,opacity);
        }
        @Override public void setAlpha(int alpha){opacity=alpha;invalidateSelf();}
        @Override public void setColorFilter(ColorFilter f){paint.setColorFilter(f);invalidateSelf();}
        @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
    }

    /** Eight by eight original glyphs, nearest-neighbor pixel rectangles. */
    private static void drawGlyph(Canvas c,Paint paint,String icon,float x,float y,float size,int alpha){
        String[] rows;
        switch(icon){
            case "sword": rows=new String[]{"......##",".....###","....###.","...###..","#.###...",".###....",".###....","##..#..."};break;
            case "shield": rows=new String[]{"########","########","########","########",".######.",".######.","..####..","...##..."};break;
            case "jump": rows=new String[]{"...##...","..####..",".######.","########","...##...","...##...","...##...",".######."};break;
            case "star": rows=new String[]{"...##...","...##...","..####..","########","########","..####..","...##...","...##..."};break;
            case "mic": rows=new String[]{"..####..","..####..","#.####.#","#.####.#","#......#",".######.","...##...","..####.."};break;
            case "voice": rows=new String[]{"...#....",".#.#..#.",".#.#..#.","##.#.###","##.#.###",".#.#..#.",".#.#..#.","...#...."};break;
            case "host": rows=new String[]{".##..##.",".##..##.","........",".##..##.","########","########","###..###","........"};break;
            case "gear": rows=new String[]{"..####..",".######.","###..###","##....##","##....##","###..###",".######.","..####.."};break;
            default:return;
        }
        float u=size/8f;
        paint.setColor(0xFF24262A);paint.setAlpha(alpha);
        for(int j=0;j<8;j++)for(int i=0;i<8;i++)if(rows[j].charAt(i)=='#')
            c.drawRect(x+i*u-u*.26f,y+j*u-u*.26f,x+(i+1)*u+u*.26f,y+(j+1)*u+u*.26f,paint);
        paint.setColor("star".equals(icon)?0xFFFFD36A:0xFFF0F0EE);paint.setAlpha(alpha);
        for(int j=0;j<8;j++)for(int i=0;i<8;i++)if(rows[j].charAt(i)=='#')
            c.drawRect(x+i*u,y+j*u,x+(i+1)*u,y+(j+1)*u,paint);
    }
}
