package com.example
import com.example.data.PublicNamePolicy
import org.junit.Assert.*
import org.junit.Test
class PublicNamePolicyTest {
    @Test fun acceptsLatinNamesAndNormalizesAccents() {
        assertTrue(PublicNamePolicy.accepts("João Díaz"))
        assertEquals("José", PublicNamePolicy.normalize("Jose\u0301"))
    }
    @Test fun rejectsImpersonationControlsAndOversizedNames() {
        listOf("Soporte Coach", "Ádmin", "S_o_p_o_r_t_e", "   ", "ADMIN", "suporte", "oficial", "Аdmin", "Ana\u200b", "Ana\u202e", "a".repeat(25), "ab").forEach {
            assertFalse(it, PublicNamePolicy.accepts(it))
            assertEquals("Invocador", PublicNamePolicy.safe(it))
        }
    }
}
