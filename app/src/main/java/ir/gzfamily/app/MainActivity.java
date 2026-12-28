package ir.gzfamily.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.io.InputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class MainActivity extends Activity {
    private final int GOLD = Color.rgb(218, 180, 91);
    private final int BG = Color.rgb(10, 11, 14);
    private final int PANEL = Color.rgb(23, 24, 29);
    private final int MUTED = Color.rgb(157, 160, 169);
    private LinearLayout root, content, nav;
    private boolean light = false;
    private String current = "home";
    private static final int PICK_FILE = 401;
    private String lastFile = "";

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        show("home");
    }

    private GradientDrawable shape(int color, int radius, int stroke) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radius));
        if (stroke != 0) d.setStroke(dp(1), stroke);
        return d;
    }
    private int dp(int n) { return (int)(n * getResources().getDisplayMetrics().density + .5f); }
    private TextView text(String s, int size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(size); t.setTextColor(color);
        t.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        t.setTypeface(Typeface.create("sans-serif", bold ? Typeface.BOLD : Typeface.NORMAL));
        t.setTextDirection(View.TEXT_DIRECTION_RTL);
        return t;
    }
    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); return l;
    }
    private LinearLayout row() {
        LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL); return l;
    }
    private void pad(View v, int all) { v.setPadding(dp(all),dp(all),dp(all),dp(all)); }
    private void gap(LinearLayout l, int h) {
        View v = new View(this); l.addView(v, new LinearLayout.LayoutParams(1,dp(h)));
    }
    private TextView button(String label, boolean primary, Runnable action) {
        TextView b = text(label, 14, primary ? Color.rgb(18,19,22) : GOLD, true);
        b.setGravity(Gravity.CENTER); b.setPadding(dp(16),dp(13),dp(16),dp(13));
        b.setBackground(shape(primary ? GOLD : PANEL, 14, primary ? GOLD : Color.rgb(60,55,43)));
        b.setOnClickListener(v -> action.run());
        return b;
    }
    private LinearLayout card() {
        LinearLayout c = column(); c.setPadding(dp(16),dp(15),dp(16),dp(15));
        c.setBackground(shape(PANEL,18,Color.rgb(43,42,39)));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1,-2);
        p.bottomMargin = dp(12); content.addView(c,p); return c;
    }
    private void show(String page) {
        current = page;
        root = column(); root.setBackgroundColor(light ? Color.rgb(245,245,247) : BG);
        setContentView(root);
        LinearLayout header = row(); header.setPadding(dp(18),dp(12),dp(18),dp(12));
        TextView mark = text("GZ",20,GOLD,true); mark.setGravity(Gravity.CENTER);
        mark.setBackground(shape(light ? Color.WHITE : PANEL,13,GOLD));
        header.addView(mark,new LinearLayout.LayoutParams(dp(48),dp(44)));
        LinearLayout brand = column(); brand.setPadding(dp(12),0,0,0);
        brand.addView(text("GZ FAMILY",17,light?Color.rgb(30,30,34):Color.WHITE,true));
        brand.addView(text("فضای خانوادگی مشترک",11,MUTED,false));
        header.addView(brand,new LinearLayout.LayoutParams(0,-2,1));
        TextView theme = button(light ? "حالت تیره" : "حالت روشن",false,() -> {light=!light;show(current);});
        header.addView(theme);
        root.addView(header);
        ScrollView scroll = new ScrollView(this); scroll.setFillViewport(false);
        content = column(); content.setPadding(dp(16),dp(10),dp(16),dp(20));
        scroll.addView(content); root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        if ("home".equals(page)) home();
        else if ("files".equals(page)) files();
        else if ("members".equals(page)) members();
        else if ("account".equals(page)) account();
        nav = row(); nav.setPadding(dp(8),dp(8),dp(8),dp(8)); nav.setBackgroundColor(light?Color.WHITE:Color.rgb(16,17,20));
        String[][] items={{"خانه","home"},{"آرشیو","files"},{"اعضا","members"},{"حساب","account"}};
        for(String[] item:items) {
            final String key=item[1];
            TextView n=text(item[0],12,current.equals(key)?GOLD:MUTED,true); n.setGravity(Gravity.CENTER);
            n.setPadding(dp(4),dp(12),dp(4),dp(12));
            n.setOnClickListener(v->show(key));
            nav.addView(n,new LinearLayout.LayoutParams(0,-2,1));
        }
        root.addView(nav);
    }
    private void title(String s, String sub) {
        TextView h=text(s,23,light?Color.rgb(25,26,30):Color.WHITE,true); content.addView(h);
        TextView d=text(sub,12,MUTED,false); content.addView(d);
        gap(content,18);
    }
    private void home() {
        title("سلام، به خانواده خوش آمدی","همه خاطره‌ها، در یک جای مشترک");
        LinearLayout hero=card();
        hero.setBackground(shape(Color.rgb(38,32,21),20,GOLD));
        hero.addView(text("GZ FAMILY",12,GOLD,true));
        gap(hero,8);
        hero.addView(text("خاطرات خانواده، همیشه کنار هم",21,Color.WHITE,true));
        gap(hero,7);
        hero.addView(text("یک فضای اختصاصی برای عکس‌ها، ویدئوها و فایل‌های خانوادگی.",13,Color.rgb(220,215,203),false));
        gap(hero,15);
        hero.addView(button("افزودن فایل از گوشی",true,()->pickFile()));
        LinearLayout stats=row(); stats.setGravity(Gravity.CENTER);
        stat(stats,"آرشیو","فایل‌های من"); stat(stats,"اعضا","خانواده");
        content.addView(stats); gap(content,12);
        LinearLayout c=card(); c.addView(text("دسترسی سریع",16,light?Color.WHITE:Color.WHITE,true)); gap(c,12);
        c.addView(button("مشاهده آرشیو خانوادگی",false,()->show("files"))); gap(c,8);
        c.addView(button("اعضای خانواده",false,()->show("members")));
        LinearLayout a=card(); a.addView(text("اطلاعیه خانواده",15,Color.WHITE,true)); gap(a,6);
        a.addView(text("هنوز اطلاعیه‌ای ثبت نشده است.",12,MUTED,false));
        LinearLayout f=card(); f.addView(text("فایل انتخاب‌شده",15,Color.WHITE,true)); gap(f,6);
        f.addView(text(lastFile.isEmpty()?"هنوز فایلی از این گوشی انتخاب نشده است.":lastFile,12,MUTED,false));
    }
    private void stat(LinearLayout parent,String value,String label) {
        LinearLayout c=column(); c.setGravity(Gravity.CENTER); c.setPadding(dp(16),dp(14),dp(16),dp(14));
        c.setBackground(shape(PANEL,16,Color.rgb(55,50,40)));
        c.addView(text(value,17,GOLD,true)); c.addView(text(label,11,MUTED,false));
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-2,1);p.setMargins(dp(4),0,dp(4),0);parent.addView(c,p);
    }
    private void files() {
        title("آرشیو خانوادگی","مدیریت فایل‌ها و خاطرات");
        LinearLayout c=card(); c.addView(text("افزودن فایل",17,Color.WHITE,true)); gap(c,8);
        c.addView(text("عکس، ویدئو، موسیقی یا سند را از حافظه گوشی انتخاب کن.",12,MUTED,false)); gap(c,12);
        c.addView(button("انتخاب فایل",true,()->pickFile()));
        LinearLayout d=card(); d.addView(text("فایل‌های انتخاب‌شده در این نسخه",15,Color.WHITE,true));gap(d,8);
        d.addView(text(lastFile.isEmpty()?"هنوز فایلی انتخاب نشده است.":lastFile,12,MUTED,false));
        gap(content,4);
        content.addView(text("توجه: این نسخه فعلاً انتخاب فایل روی همین گوشی را انجام می‌دهد؛ همگام‌سازی ابری و نمایش فایل‌های اعضای دیگر هنوز متصل نشده است.",12,GOLD,false));
    }
    private void members() {
        title("اعضای خانواده","فضای اختصاصی اعضای تأییدشده");
        LinearLayout c=card(); c.addView(text("مدیریت اعضا",17,Color.WHITE,true));gap(c,8);
        c.addView(text("برای نمایش اعضا، تأیید عضویت و نقش مدیر باید سرویس حساب خانوادگی متصل شود.",12,MUTED,false));
        gap(c,12); c.addView(button("راهنمای عضویت",false,()->new AlertDialog.Builder(this).setTitle("عضویت در GZ Family").setMessage("در نسخه کامل، عضویت با کد خانواده یا لینک دعوت انجام می‌شود و مدیر خانواده آن را تأیید می‌کند.").setPositiveButton("باشه",null).show()));
    }
    private void account() {
        title("حساب کاربری","تنظیمات برنامه");
        LinearLayout c=card(); c.addView(text("تنظیمات ظاهری",16,Color.WHITE,true));gap(c,12);
        c.addView(button("تغییر پوسته برنامه",false,()->{light=!light;show("account");}));
        LinearLayout d=card(); d.addView(text("درباره GZ Family",16,Color.WHITE,true));gap(d,8);
        d.addView(text("نسخه آزمایشی بومی اندروید ۱.۱\nاین برنامه بدون باز کردن سایت اجرا می‌شود.",12,MUTED,false));
    }
    private void pickFile() {
        Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE); i.setType("*/*");
        i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE,false);
        try { startActivityForResult(i,PICK_FILE); }
        catch(Exception e){Toast.makeText(this,"انتخاب‌گر فایل در دسترس نیست.",Toast.LENGTH_SHORT).show();}
    }
    @Override protected void onActivityResult(int requestCode,int resultCode,Intent data) {
        super.onActivityResult(requestCode,resultCode,data);
        if(requestCode==PICK_FILE && resultCode==RESULT_OK && data!=null && data.getData()!=null) {
            Uri uri=data.getData();
            try {
                String name="family-file-"+System.currentTimeMillis();
                String mime=getContentResolver().getType(uri);
                String ext=(mime==null?"":mime.contains("image")?".jpg":mime.contains("video")?".mp4":mime.contains("audio")?".audio":" .file").trim();
                File out=new File(getFilesDir(),name+ext);
                try(InputStream in=getContentResolver().openInputStream(uri);FileOutputStream stream=new FileOutputStream(out)) {
                    byte[] buf=new byte[8192];int n;while((n=in.read(buf))>0)stream.write(buf,0,n);
                }
                lastFile=out.getName();
                Toast.makeText(this,"فایل در حافظه خصوصی برنامه ذخیره شد.",Toast.LENGTH_LONG).show();
                show("files");
            } catch(Exception e) {
                Toast.makeText(this,"خواندن فایل انجام نشد.",Toast.LENGTH_LONG).show();
            }
        }
    }
    @Override public void onBackPressed() {
        if(!"home".equals(current)) show("home"); else super.onBackPressed();
    }
}
