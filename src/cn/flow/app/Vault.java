package cn.flow.app;

import android.content.Context;
import android.security.keystore.*;
import android.util.AtomicFile;
import java.io.*;
import java.nio.file.Files;
import java.security.KeyStore;
import javax.crypto.*;

final class Vault {
  private static SecretKey key() throws Exception {
    String alias = "flow.profiles.v2";
    KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
    ks.load(null);
    if (ks.containsAlias(alias)) return (SecretKey) ks.getKey(alias, null);
    KeyGenerator gen = KeyGenerator.getInstance("AES", "AndroidKeyStore");
    gen.init(
        new KeyGenParameterSpec.Builder(
                alias, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build());
    return gen.generateKey();
  }

  static AtomicFile file(Context ctx) {
    return new AtomicFile(new File(ctx.getFilesDir(), "feeds.bin"));
  }

  static void write(Context ctx, Catalog cat) throws Exception {
    byte[] bytes = cat.seal(key());
    AtomicFile f = file(ctx);
    FileOutputStream out = f.startWrite();
    try {
      out.write(bytes);
      out.getFD().sync();
      f.finishWrite(out);
    } catch (Exception e) {
      f.failWrite(out);
      throw e;
    }
    if (!java.util.Arrays.equals(bytes, f.readFully())) throw new IOException();
  }

  static Catalog load(Context ctx) throws Exception {
    File home = ctx.getFilesDir(), old = new File(home, "nodes");
    new File(home, "pending").delete();
    for (String file : new String[] {"runtime/config.yaml", "runtime/tun.yml", "probe/config.yaml"})
      new File(home, file).delete();
    AtomicFile f = file(ctx);
    Catalog cat = new Catalog();
    if (f.getBaseFile().exists()) cat = Catalog.open(key(), f.readFully());
    else if (old.exists()) {
      int i = ctx.getSharedPreferences("flow", 0).getInt("idx", 0);
      cat.feeds.add(
          new Feed("本地配置 · 0.1", "", old.lastModified(), Files.readAllBytes(old.toPath()), i));
      write(ctx, cat);
      if (!f.getBaseFile().exists()) throw new IOException();
      Catalog.open(key(), f.readFully());
      Events.note("已迁移旧版配置");
    }
    if (old.exists() && !old.delete()) Events.note("旧版配置清理失败");
    return cat;
  }
}
