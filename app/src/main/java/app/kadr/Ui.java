package app.kadr;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.*;
import android.widget.*;

final class Ui {
    static final int BG = 0xff000000, PANEL = 0xff17181b, EDGE = 0xff303139,
        PAPER = 0xfff9faff, MUTED = 0xffb1b4be, ACCENT = 0xffc7d8ff, INK = 0xff12182a;

    static int dp(Context context, float value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    static GradientDrawable bg(int color, int radius, Context context) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(context, radius));
        return drawable;
    }

    static GradientDrawable glass(Context context, int radius) {
        GradientDrawable drawable = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
            new int[]{0xcf262932, 0xc014161b, 0xf10a0b0e});
        drawable.setCornerRadius(dp(context, radius));
        drawable.setStroke(dp(context, 1), 0x35ffffff);
        return drawable;
    }

    static void interactive(View view, int color, int radius) {
        view.setBackground(new RippleDrawable(ColorStateList.valueOf(0x34ffffff),
            color == PANEL ? glass(view.getContext(), radius) : bg(color, radius, view.getContext()),
            bg(0xffffffff, radius, view.getContext())));
    }

    static TextView text(Context c, String value, int size, int color, String font) {
        TextView view = new TextView(c);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setTypeface(Typeface.create(font, Typeface.NORMAL));
        view.setIncludeFontPadding(false);
        return view;
    }

    static LinearLayout column(Context c) {
        LinearLayout layout = new LinearLayout(c);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    static LinearLayout row(Context c) {
        LinearLayout layout = new LinearLayout(c);
        layout.setGravity(Gravity.CENTER_VERTICAL);
        return layout;
    }

    static TextView button(Context c, String value, int color, int fill, View.OnClickListener callback) {
        TextView view = text(c, value, 14, color, "sans-serif-medium");
        view.setGravity(Gravity.CENTER);
        view.setPadding(dp(c, 15), 0, dp(c, 15), 0);
        view.setMinHeight(dp(c, 46));
        view.setFocusable(true);
        interactive(view, fill, 14);
        view.setOnClickListener(callback);
        return view;
    }

    static TextView round(Context context,String caption,boolean primary,View.OnClickListener click){
        TextView item=text(context,caption,primary?22:15,primary?INK:PAPER,"sans-serif-medium");
        item.setGravity(Gravity.CENTER);item.setFocusable(true);item.setOnClickListener(click);
        interactive(item,primary?ACCENT:0xdd252933,40);
        item.setContentDescription(primary?"Воспроизведение":caption+" секунд");
        return item;
    }

    static final class Icon extends View {
        private final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final String type;
        private final int color;
        Icon(Context context, String type, int color) {
            super(context);
            this.type = type;
            this.color = color;
        }
        @Override protected void onDraw(Canvas c) {
            super.onDraw(c);
            float size = Math.min(getWidth(), getHeight()) * .56f;
            c.save();
            c.translate((getWidth() - size) / 2, (getHeight() - size) / 2);
            c.scale(size / 24f, size / 24f);
            pen.setColor(color);
            pen.setStyle(Paint.Style.STROKE);
            pen.setStrokeWidth(1.8f);
            pen.setStrokeJoin(Paint.Join.ROUND);
            pen.setStrokeCap(Paint.Cap.ROUND);
            switch (type) {
                case "tune":
                    line(c,3,6,6,6);line(c,12,6,21,6);c.drawCircle(9,6,2.6f,pen);
                    line(c,3,17,12,17);line(c,18,17,21,17);c.drawCircle(15,17,2.6f,pen);
                    break;
                case "down":
                    line(c,12,3,12,15);line(c,6,10,12,16,18,10);line(c,3,16,3,21,21,21,21,16);
                    break;
                case "logo":
                    line(c, 8,2, 3,2, 3,7);
                    line(c, 16,2, 21,2, 21,7);
                    line(c, 3,17, 3,22, 8,22);
                    line(c, 21,17, 21,22, 16,22);
                    pen.setStyle(Paint.Style.FILL);
                    line(c, 10,7, 16,12, 10,17, 10,7);
                    break;
                case "home":
                    line(c, 2,10, 12,2, 22,10, 20,10, 20,21, 15,21, 15,14, 9,14, 9,21, 4,21, 4,10);
                    break;
                case "catalog":
                    for(int x : new int[]{3,14}) for(int y : new int[]{3,14}) c.drawRoundRect(x,y,x+7,y+7,1.5f,1.5f,pen);
                    break;
                case "search":
                    c.drawCircle(10,10,6.5f,pen); line(c,15,15,21,21);
                    break;
                case "saved":
                    line(c, 5,3, 19,3, 19,22, 12,17, 5,22, 5,3);
                    break;
                case "back":
                    line(c, 12,5, 5,12, 12,19); line(c, 5,12, 21,12);
                    break;
                case "open":
                    line(c,2,7, 2,20, 20,20, 23,9, 6,9, 2,20);
                    line(c,2,7, 2,4, 9,4, 12,7, 20,7, 20,9);
                    break;
                case "play":
                    pen.setStyle(Paint.Style.FILL); line(c, 7,3, 21,12, 7,21, 7,3);
                    break;
                case "pause":
                    pen.setStyle(Paint.Style.FILL); c.drawRoundRect(6,4,10,20,1,1,pen); c.drawRoundRect(14,4,18,20,1,1,pen);
                    break;
                default:
                    line(c, 5,12, 19,12); line(c, 12,5, 12,19);
            }
            c.restore();
        }
        private void line(Canvas c, float... coords) {
            Path path = new Path();
            path.moveTo(coords[0], coords[1]);
            for (int i = 2; i < coords.length; i += 2) path.lineTo(coords[i], coords[i + 1]);
            c.drawPath(path, pen);
        }
    }
}
