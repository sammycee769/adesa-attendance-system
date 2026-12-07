package com.adesa.attendance.recruitment;
import javax.crypto.*;import javax.crypto.spec.*;import java.util.*;import java.security.SecureRandom;import java.nio.charset.StandardCharsets;import org.springframework.beans.factory.annotation.Value;import org.springframework.stereotype.Component;
/** Versioned AES-GCM envelope; missing configuration fails closed when CV data is used. */
@Component
public class RecruitmentCvVault {
 private final byte[] key;private final SecureRandom random=new SecureRandom();
 public RecruitmentCvVault(@Value("${enterprise.recruitment.encryption-key:}")String encoded){if(encoded.isBlank()){key=null;return;}try{key=Base64.getDecoder().decode(encoded);if(key.length!=32)throw new IllegalArgumentException();}catch(IllegalArgumentException e){throw new IllegalStateException("Recruitment requires a base64 32-byte CV encryption key");}}
 public byte[] seal(UUID application,byte[] data){if(key==null)throw new IllegalStateException("Recruitment CV encryption is not configured");byte[] iv=new byte[12];random.nextBytes(iv);byte[] encrypted=crypt(Cipher.ENCRYPT_MODE,application,iv,data);byte[] output=new byte[13+encrypted.length];output[0]=1;System.arraycopy(iv,0,output,1,12);System.arraycopy(encrypted,0,output,13,encrypted.length);return output;}
 public byte[] open(UUID application,byte[] envelope){if(envelope.length<29||envelope[0]!=1)throw new IllegalStateException("Unsupported CV storage format");return crypt(Cipher.DECRYPT_MODE,application,Arrays.copyOfRange(envelope,1,13),Arrays.copyOfRange(envelope,13,envelope.length));}
 private byte[] crypt(int mode,UUID application,byte[] iv,byte[] input){if(key==null)throw new IllegalStateException("Recruitment CV encryption is not configured");try{var cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(mode,new SecretKeySpec(key,"AES"),new GCMParameterSpec(128,iv));cipher.updateAAD(("recruitment-cv:"+application).getBytes(StandardCharsets.UTF_8));return cipher.doFinal(input);}catch(Exception e){throw new IllegalStateException("Private CV integrity check failed");}}
}
