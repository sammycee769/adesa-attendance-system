package com.adesa.attendance.recruitment;
import java.util.*;import org.junit.jupiter.api.Test;import static org.assertj.core.api.Assertions.*;
class RecruitmentCvVaultTest {
 @Test void encryptedCvsAreBoundToTheirApplicationAndTamperEvident(){var vault=new RecruitmentCvVault(Base64.getEncoder().encodeToString(new byte[32]));var id=UUID.randomUUID();byte[] plain="Synthetic confidential CV".getBytes();var first=vault.seal(id,plain);assertThat(first).isNotEqualTo(vault.seal(id,plain));assertThat(vault.open(id,first)).isEqualTo(plain);assertThatThrownBy(()->vault.open(UUID.randomUUID(),first)).hasMessageContaining("integrity");first[first.length-1]^=1;assertThatThrownBy(()->vault.open(id,first)).hasMessageContaining("integrity");}
 @Test void missingOrMalformedKeysFailClosed(){assertThatThrownBy(()->new RecruitmentCvVault("bad")).hasMessageContaining("32-byte");assertThatThrownBy(()->new RecruitmentCvVault("").seal(UUID.randomUUID(),new byte[2])).hasMessageContaining("not configured");}
}
