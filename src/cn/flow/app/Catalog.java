package cn.flow.app;

import java.io.*;
import java.util.*;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;

final class Catalog {
  static final int MAX = 8;
  final ArrayList<Feed> feeds = new ArrayList<>();
  int current = 0;

  Feed active() {
    return feeds.isEmpty() ? null : feeds.get(current);
  }

  byte[] seal(SecretKey key) throws Exception {
    if (feeds.size() > MAX) throw new IOException();
    Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
    c.init(Cipher.ENCRYPT_MODE, key);
    if (c.getIV().length != 12) throw new IOException();
    ByteArrayOutputStream plain = new ByteArrayOutputStream();
    DataOutputStream w = new DataOutputStream(plain);
    w.writeInt(2);
    w.writeInt(feeds.size());
    w.writeInt(current);
    for (Feed f : feeds) {
      w.writeUTF(f.title);
      w.writeUTF(f.link);
      w.writeLong(f.updated);
      w.writeInt(f.index);
      w.writeInt(f.raw.length);
      w.write(f.raw);
      if (plain.size() > 6 * 1024 * 1024) throw new IOException();
    }
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    out.write(c.getIV());
    out.write(c.doFinal(plain.toByteArray()));
    return out.toByteArray();
  }

  static Catalog open(SecretKey key, byte[] bytes) throws Exception {
    Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
    c.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, bytes, 0, 12));
    DataInputStream in =
        new DataInputStream(new ByteArrayInputStream(c.doFinal(bytes, 12, bytes.length - 12)));
    if (in.readInt() != 2) throw new IOException();
    Catalog cat = new Catalog();
    int count = in.readInt();
    cat.current = in.readInt();
    if (count < 0 || count > MAX || cat.current < 0 || cat.current >= Math.max(1, count))
      throw new IOException();
    for (int i = 0; i < count; i++) {
      String name = in.readUTF(), url = in.readUTF();
      long time = in.readLong();
      int idx = in.readInt(), size = in.readInt();
      if (size < 1 || size > Feed.MAX) throw new IOException();
      byte[] raw = new byte[size];
      in.readFully(raw);
      cat.feeds.add(new Feed(name, url, time, raw, idx));
    }
    return cat;
  }
}
