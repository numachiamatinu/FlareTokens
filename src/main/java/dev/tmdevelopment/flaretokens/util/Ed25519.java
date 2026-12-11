package dev.tmdevelopment.flaretokens.util;

import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.util.Arrays;

/**
 * Ed25519 signature check (verify only, no signing code). Uses the JDK's own Ed25519 when it has it (Java 15+);
 * on older Java it uses the plain math of RFC 8032 written with BigInteger, so it works on every server version.
 */
public final class Ed25519 {
   private static final BigInteger P = BigInteger.ONE.shiftLeft(255).subtract(BigInteger.valueOf(19));
   private static final BigInteger L = BigInteger.ONE.shiftLeft(252).add(new BigInteger("27742317777372353535851937790883648493"));
   private static final BigInteger D = BigInteger.valueOf(-121665).multiply(BigInteger.valueOf(121666).modInverse(P)).mod(P);
   private static final BigInteger I = BigInteger.valueOf(2).modPow(P.subtract(BigInteger.ONE).shiftRight(2), P);
   private static final BigInteger[] B;
   private static final byte[] X509_PREFIX = {0x30, 0x2a, 0x30, 0x05, 0x06, 0x03, 0x2b, 0x65, 0x70, 0x03, 0x21, 0x00};

   static {
      BigInteger by = BigInteger.valueOf(4).multiply(BigInteger.valueOf(5).modInverse(P)).mod(P);
      B = new BigInteger[]{xRecover(by), by};
   }

   private Ed25519() {
   }

   /** true if sig (64 bytes) is a valid signature of message by the public key (32 bytes). */
   public static boolean verify(byte[] publicKey, byte[] message, byte[] sig) {
      if (publicKey == null || publicKey.length != 32 || sig == null || sig.length != 64 || message == null) {
         return false;
      }
      Boolean jdk = jdkVerify(publicKey, message, sig);
      if (jdk != null) {
         return jdk;
      }
      try {
         return mathVerify(publicKey, message, sig);
      } catch (RuntimeException e) {
         return false;
      }
   }

   public static boolean verify(byte[] publicKey, String message, byte[] sig) {
      return verify(publicKey, message.getBytes(StandardCharsets.UTF_8), sig);
   }

   /** The JDK's Ed25519 (Java 15+), or null when this Java doesn't have it. */
   private static Boolean jdkVerify(byte[] publicKey, byte[] message, byte[] sig) {
      try {
         byte[] der = new byte[X509_PREFIX.length + 32];
         System.arraycopy(X509_PREFIX, 0, der, 0, X509_PREFIX.length);
         System.arraycopy(publicKey, 0, der, X509_PREFIX.length, 32);
         PublicKey key = KeyFactory.getInstance("Ed25519").generatePublic(new X509EncodedKeySpec(der));
         Signature s = Signature.getInstance("Ed25519");
         s.initVerify(key);
         s.update(message);
         return s.verify(sig);
      } catch (java.security.NoSuchAlgorithmException e) {
         return null;
      } catch (Exception e) {
         return false;
      }
   }

   static boolean mathVerify(byte[] publicKey, byte[] message, byte[] sig) throws RuntimeException {
      BigInteger[] r = decodePoint(Arrays.copyOfRange(sig, 0, 32));
      BigInteger[] a = decodePoint(publicKey);
      if (r == null || a == null) {
         return false;
      }
      BigInteger s = littleEndian(Arrays.copyOfRange(sig, 32, 64));
      if (s.compareTo(L) >= 0) {
         return false;
      }
      byte[] h;
      try {
         MessageDigest md = MessageDigest.getInstance("SHA-512");
         md.update(sig, 0, 32);
         md.update(publicKey);
         md.update(message);
         h = md.digest();
      } catch (java.security.NoSuchAlgorithmException e) {
         return false;
      }
      BigInteger k = littleEndian(h).mod(L);
      BigInteger[] left = scalarMult(B, s);
      BigInteger[] right = add(r, scalarMult(a, k));
      return left[0].equals(right[0]) && left[1].equals(right[1]);
   }

   private static BigInteger littleEndian(byte[] b) {
      byte[] big = new byte[b.length];
      for (int i = 0; i < b.length; i++) {
         big[i] = b[b.length - 1 - i];
      }
      return new BigInteger(1, big);
   }

   private static BigInteger xRecover(BigInteger y) {
      BigInteger yy = y.multiply(y);
      BigInteger xx = yy.subtract(BigInteger.ONE).multiply(D.multiply(yy).add(BigInteger.ONE).modInverse(P)).mod(P);
      BigInteger x = xx.modPow(P.add(BigInteger.valueOf(3)).shiftRight(3), P);
      if (!x.multiply(x).subtract(xx).mod(P).equals(BigInteger.ZERO)) {
         x = x.multiply(I).mod(P);
      }
      if (x.testBit(0)) {
         x = P.subtract(x);
      }
      return x;
   }

   private static BigInteger[] decodePoint(byte[] s) {
      byte[] c = s.clone();
      boolean sign = (c[31] & 0x80) != 0;
      c[31] &= 0x7f;
      BigInteger y = littleEndian(c);
      if (y.compareTo(P) >= 0) {
         return null;
      }
      BigInteger x = xRecover(y);
      if (x.testBit(0) != sign) {
         x = P.subtract(x);
      }
      if (x.signum() == 0 && sign) {
         return null;
      }
      BigInteger[] pt = {x, y};
      return onCurve(pt) ? pt : null;
   }

   private static boolean onCurve(BigInteger[] pt) {
      BigInteger x = pt[0];
      BigInteger y = pt[1];
      BigInteger xx = x.multiply(x);
      BigInteger yy = y.multiply(y);
      return yy.subtract(xx).subtract(BigInteger.ONE).subtract(D.multiply(xx).multiply(yy)).mod(P).equals(BigInteger.ZERO);
   }

   private static BigInteger[] add(BigInteger[] p, BigInteger[] q) {
      BigInteger x1 = p[0];
      BigInteger y1 = p[1];
      BigInteger x2 = q[0];
      BigInteger y2 = q[1];
      BigInteger t = D.multiply(x1).multiply(x2).multiply(y1).multiply(y2).mod(P);
      BigInteger x3 = x1.multiply(y2).add(x2.multiply(y1)).multiply(BigInteger.ONE.add(t).modInverse(P)).mod(P);
      BigInteger y3 = y1.multiply(y2).add(x1.multiply(x2)).multiply(BigInteger.ONE.subtract(t).mod(P).modInverse(P)).mod(P);
      return new BigInteger[]{x3, y3};
   }

   private static BigInteger[] scalarMult(BigInteger[] p, BigInteger e) {
      BigInteger[] q = {BigInteger.ZERO, BigInteger.ONE};
      for (int i = e.bitLength() - 1; i >= 0; i--) {
         q = add(q, q);
         if (e.testBit(i)) {
            q = add(q, p);
         }
      }
      return q;
   }
}
