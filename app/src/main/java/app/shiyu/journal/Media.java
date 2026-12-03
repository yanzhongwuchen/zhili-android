package app.shiyu.journal;

import android.content.Context;
import android.graphics.*;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.util.Base64;
import org.json.JSONArray;
import java.io.*;
import java.nio.charset.StandardCharsets;

final class Media {
    record Input(String text, JSONArray images) {}
    private static final int EDGE=1440;
    static Input read(Context c,String uri,String mime,Shiyu.Generation job)throws Exception {
        Uri file=Uri.parse(uri);
        if("https".equals(file.getScheme()))return new Input(readPage(uri,job),new JSONArray());
        if(!"content".equals(file.getScheme()))throw new IllegalArgumentException("请从文件选择器导入");
        JSONArray pictures=new JSONArray();
        if(mime.startsWith("image/")){
            BitmapFactory.Options size=new BitmapFactory.Options();size.inJustDecodeBounds=true;
            try(InputStream in=c.getContentResolver().openInputStream(file)){BitmapFactory.decodeStream(in,null,size);}
            if(size.outWidth<1||size.outHeight<1)throw new IllegalArgumentException("无法读取此图片");
            BitmapFactory.Options opt=new BitmapFactory.Options();opt.inSampleSize=1;
            while(Math.max(size.outWidth,size.outHeight)/opt.inSampleSize>EDGE*1.5)opt.inSampleSize*=2;
            try(InputStream in=c.getContentResolver().openInputStream(file)){add(pictures,BitmapFactory.decodeStream(in,null,opt));}
        }else if(mime.equals("application/pdf")){
            try(ParcelFileDescriptor fd=c.getContentResolver().openFileDescriptor(file,"r");PdfRenderer pdf=new PdfRenderer(fd)){
                if(pdf.getPageCount()>8)throw new IllegalArgumentException("请截取要整理的 PDF 页面，每次最多 8 页");
                for(int i=0;i<pdf.getPageCount();i++)try(PdfRenderer.Page page=pdf.openPage(i)){
                    float scale=(float)EDGE/Math.max(page.getWidth(),page.getHeight());
                    Bitmap b=Bitmap.createBitmap(Math.max(1,Math.round(page.getWidth()*scale)),Math.max(1,Math.round(page.getHeight()*scale)),Bitmap.Config.ARGB_8888);
                    b.eraseColor(Color.WHITE);page.render(b,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);add(pictures,b);
                }
            }
        }else{
            try(InputStream in=c.getContentResolver().openInputStream(file);ByteArrayOutputStream buf=new ByteArrayOutputStream()){
                byte[] bytes=new byte[4096];int n;
                while((n=in.read(bytes))!=-1){if(buf.size()+n>100000)throw new IllegalArgumentException("文本过长，请分段发送，每次最多 100 KB");buf.write(bytes,0,n);}
                return new Input(new String(buf.toByteArray(),StandardCharsets.UTF_8),pictures);
            }
        }
        return new Input("请根据附件原文整理。",pictures);
    }
    private static String readPage(String address,Shiyu.Generation job)throws Exception {
        java.net.URL url=new java.net.URL(address);
        if(!url.getProtocol().equals("https")||url.getUserInfo()!=null||url.getHost().isEmpty())throw new IllegalArgumentException("请填写 HTTPS 网页地址");
        java.net.HttpURLConnection conn=(java.net.HttpURLConnection)url.openConnection();
        try{
            job.attach(conn);
            conn.setInstanceFollowRedirects(false);conn.setConnectTimeout(10000);conn.setReadTimeout(15000);
            int status=conn.getResponseCode();
            if(status<200||status>=300)throw new IllegalArgumentException("网页返回 "+status+"，请粘贴最终页面地址或正文");
            String type=conn.getContentType()==null?"":conn.getContentType();
            if(!type.startsWith("text/")&&!type.startsWith("application/xhtml"))throw new IllegalArgumentException("此链接未返回网页文字");
            java.nio.charset.Charset encoding=StandardCharsets.UTF_8;
            java.util.regex.Matcher cs=java.util.regex.Pattern.compile("(?i)charset=\\s*\"?([\\w-]+)").matcher(type);
            if(cs.find())try{encoding=java.nio.charset.Charset.forName(cs.group(1));}catch(Exception ignored){}
            try(InputStream in=conn.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] buf=new byte[8192];int n;while((n=in.read(buf))!=-1){
                    if(out.size()+n>1024*1024)throw new IllegalArgumentException("网页过大，请粘贴要整理的段落");
                    out.write(buf,0,n);
                }
                String raw=new String(out.toByteArray(),encoding);
                if(!type.startsWith("text/plain"))raw=android.text.Html.fromHtml(raw.replaceAll("(?is)<(script|style)\\b[^>]*>.*?</\\1\\s*>"," "),android.text.Html.FROM_HTML_MODE_COMPACT).toString();
                if(raw.trim().isEmpty())throw new IllegalArgumentException("未读取到网页正文，请直接粘贴");
                if(raw.trim().length()>ModelContext.LIMIT)throw new IllegalArgumentException(ModelContext.TOO_LONG);
                return "来源网页 "+address+"\n"+raw.trim();
            }
        }finally{job.detach();conn.disconnect();}
    }
    private static void add(JSONArray pictures,Bitmap b){
        if(b==null)throw new IllegalArgumentException("图片格式无法读取");
        try{ByteArrayOutputStream bytes=new ByteArrayOutputStream();b.compress(Bitmap.CompressFormat.JPEG,82,bytes);
            pictures.put("data:image/jpeg;base64,"+Base64.encodeToString(bytes.toByteArray(),Base64.NO_WRAP));
        }finally{b.recycle();}
    }
}
