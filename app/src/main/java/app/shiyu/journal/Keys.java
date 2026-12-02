package app.shiyu.journal;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;

final class Keys {
    private final SharedPreferences p;
    record Connection(URL endpoint,String model,String token) {}
    static final String BASE="https://api.deepseek.com/v1";
    Keys(Context c){this(c,"provider");}
    Keys(Context c,String profile){p=c.getSharedPreferences(profile,Context.MODE_PRIVATE);}
    String base(){return p.getString("base",BASE);}
    String model(){return p.getString("model","deepseek-flash");}
    boolean active(){return p.getBoolean("active",false);}
    boolean configured(){return p.contains("base") || p.contains("model") || hasKey();}
    boolean hasKey(){return p.contains("cipher");}
    synchronized Connection connection() throws Exception { return new Connection(endpoint(base()),model(),token()); }
    private SecretKey key() throws Exception {
        KeyStore ks=KeyStore.getInstance("AndroidKeyStore"); ks.load(null);
        if(ks.containsAlias("provider")) return (SecretKey)ks.getKey("provider",null);
        KeyGenerator g=KeyGenerator.getInstance("AES","AndroidKeyStore");
        g.init(new KeyGenParameterSpec.Builder("provider",KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
        return g.generateKey();
    }
    String token() throws Exception {
        String stored=p.getString("cipher","");
        if(stored.isEmpty()) return "";
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(128,Base64.decode(p.getString("iv",""),Base64.DEFAULT)));
        return new String(c.doFinal(Base64.decode(stored,Base64.DEFAULT)),StandardCharsets.UTF_8);
    }
    static URL endpoint(String base) throws Exception {
        URL raw;
        try{raw=new URL(base);raw.toURI();}
        catch(java.net.MalformedURLException | java.net.URISyntaxException invalid){
            throw new IllegalArgumentException("请填写完整的 API 地址，例如 https://服务域名/v1。");
        }
        boolean loop=raw.getHost().equals("127.0.0.1") || raw.getHost().equals("localhost");
        if(raw.getHost().isEmpty() || raw.getUserInfo()!=null || raw.getQuery()!=null || raw.getRef()!=null ||
            !(raw.getProtocol().equals("https") || (loop && raw.getProtocol().equals("http"))))
            throw new IllegalArgumentException("请填写 HTTPS 接口地址，手机本机服务也可使用 HTTP。");
        String path=base.replaceAll("/+$","");
        return new URL(path.endsWith("/chat/completions")?path:path+"/chat/completions");
    }
    synchronized Connection preview(String base,String model,String typed,boolean clear) throws Exception {
        URL address=endpoint(base);
        String value=clear?"":typed.trim();
        if(value.isEmpty()&&!clear&&address.toExternalForm().equals(endpoint(base()).toExternalForm()))value=token();
        for(int n=0;n<value.length();n++){
            if(value.charAt(n)<33 || value.charAt(n)>126)throw new IllegalArgumentException("API Key 含有空格或无效字符，请重新粘贴。");
        }
        return new Connection(address,model.trim(),value);
    }
    synchronized void save(String base,String model,String token,boolean active) throws Exception {
        endpoint(base);
        if(model.isEmpty()) throw new IllegalArgumentException("请填写服务商提供的模型名称。");
        SharedPreferences.Editor e=p.edit().putString("base",base).putString("model",model).putBoolean("active",active);
        if(token.isEmpty()) e.remove("cipher").remove("iv");
        else {
            Cipher c=Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.ENCRYPT_MODE,key());
            e.putString("cipher",Base64.encodeToString(c.doFinal(token.getBytes(StandardCharsets.UTF_8)),Base64.NO_WRAP));
            e.putString("iv",Base64.encodeToString(c.getIV(),Base64.NO_WRAP));
        }
        if(!e.commit()) throw new IllegalStateException("设置保存失败。");
    }
}
