package id.temantumbuh.app.ui.auth

import id.temantumbuh.app.R
import id.temantumbuh.app.domain.navigation.Routes
import id.temantumbuh.app.inEn
import id.temantumbuh.app.inId
import id.temantumbuh.app.ui.common.UiText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** TT-034: client mirrors of the password policy and the phone format, the legal text parser and the routes. */
class AuthRulesTT034Test {

    private fun ok(p: String, email: String? = "ibu@example.com") = PasswordPolicy.check(p, email).allMet

    @Test fun `a password that meets every rule is accepted`() {
        assertTrue(ok("Rahasia#2026"))
        assertNull(AuthValidation.newPassword("Rahasia#2026", "ibu@example.com"))
        assertTrue(ok("Aa1!aaaaaa")) // exactly 10 bytes
    }

    @Test fun `length is counted in UTF-8 bytes, 10 to 72`() {
        assertFalse(PasswordPolicy.check("Aa1!aaaaa", null).length) // 9 bytes
        assertTrue(PasswordPolicy.check("Aa1!aaaaaa", null).length) // 10
        val max = "Aa1!" + "a".repeat(68) // 72 bytes
        assertTrue(PasswordPolicy.check(max, null).length)
        assertFalse(PasswordPolicy.check(max + "a", null).length) // 73
        // 9 characters but 12 bytes ("é" is 2 bytes in UTF-8): long enough.
        assertEquals(12, PasswordPolicy.byteLength("Aa1!éééaa"))
        assertTrue(PasswordPolicy.check("Aa1!éééaa", null).length)
        // 39 characters but 74 bytes: too long.
        assertFalse(PasswordPolicy.check("Aa1!" + "é".repeat(35), null).length)
        assertEquals("Minimal 10 karakter", AuthValidation.newPassword("Aa1!", null)?.inId)
        assertEquals("At least 10 characters", AuthValidation.newPassword("Aa1!", null)?.inEn)
        assertTrue(AuthValidation.newPassword(max + "a", null)!!.inId.startsWith("Maksimal 72 karakter"))
    }

    @Test fun `each character class is required`() {
        val noLower = PasswordPolicy.check("RAHASIA#2026", null)
        assertFalse(noLower.lowercase); assertTrue(noLower.uppercase)
        assertFalse(PasswordPolicy.check("rahasia#2026", null).uppercase)
        assertFalse(PasswordPolicy.check("Rahasia#abcd", null).digit)
        assertFalse(PasswordPolicy.check("Rahasia12026", null).symbol)
        assertFalse(PasswordPolicy.check("Rahasia 2026", null).symbol) // a space is not a symbol
        assertTrue(PasswordPolicy.check("Rahasia_2026", null).symbol)
        assertEquals("Tambahkan minimal satu huruf kecil (a–z)", AuthValidation.newPassword("RAHASIA#2026")?.inId)
        assertEquals("Tambahkan minimal satu huruf besar (A–Z)", AuthValidation.newPassword("rahasia#2026")?.inId)
        assertEquals("Tambahkan minimal satu angka (0–9)", AuthValidation.newPassword("Rahasia#abcd")?.inId)
        assertEquals("Tambahkan minimal satu simbol, misalnya ! ? # @", AuthValidation.newPassword("Rahasia12026")?.inId)
    }

    @Test fun `the email name must not be in the password, case-insensitive, from 3 characters`() {
        assertFalse(PasswordPolicy.check("xxBundaAni#26", "bundaani@example.com").noEmailName)
        assertFalse(PasswordPolicy.check("BUNDAANI#2026x", "BundaAni@Example.com").noEmailName)
        assertTrue(PasswordPolicy.check("Rahasia#2026", "bundaani@example.com").noEmailName)
        // Local part shorter than 3 characters: the rule does not apply.
        assertTrue(PasswordPolicy.check("Ab#2026xxyy", "ab@example.com").noEmailName)
        // No complete email yet (or none): nothing to compare.
        assertTrue(PasswordPolicy.check("Rahasia#2026", "rahasia").noEmailName)
        assertTrue(PasswordPolicy.check("Rahasia#2026", null).noEmailName)
        assertEquals("rahasia", PasswordPolicy.emailName(" Rahasia@x.id "))
        assertEquals(
            "Kata sandi tidak boleh memuat nama email Anda",
            AuthValidation.newPassword("Rahasia#2026", "rahasia@example.com")?.inId,
        )
    }

    @Test fun `the checklist lists every rule in order`() {
        val items = passwordChecklist(PasswordPolicy.check("abc", "ibu@example.com"))
        assertEquals(
            listOf("10–72 karakter", "Memuat huruf kecil (a–z)", "Memuat huruf besar (A–Z)", "Memuat angka (0–9)", "Memuat simbol, misalnya ! ? # @", "Tidak memuat nama email Anda"),
            items.map { it.first.inId },
        )
        assertEquals(listOf(false, true, false, false, false, true), items.map { it.second })
    }

    @Test fun `Indonesian mobile numbers are validated and normalised`() {
        assertEquals("+6281234567890", PhoneValidation.normalize("081234567890"))
        assertEquals("+6281234567890", PhoneValidation.normalize("+6281234567890"))
        assertEquals("+6281234567890", PhoneValidation.normalize("6281234567890"))
        assertEquals("+6281234567890", PhoneValidation.normalize("0812-3456-7890"))
        assertEquals("+6281234567890", PhoneValidation.normalize("+62 812 3456 7890"))
        assertEquals("+628123456789", PhoneValidation.normalize("08123456789"))
        // 10 and 13 digits (national 08… form) are the limits.
        assertEquals("+62812345678", PhoneValidation.normalize("0812345678"))
        assertNull(PhoneValidation.normalize("081234567"))
        assertEquals("+62812345678901", PhoneValidation.normalize("0812345678901"))
        assertNull(PhoneValidation.normalize("08123456789012"))
        // Not a mobile number, letters, other country codes.
        assertNull(PhoneValidation.normalize("0212345678"))
        assertNull(PhoneValidation.normalize("08123abc890"))
        assertNull(PhoneValidation.normalize("+6581234567"))
        assertNull(PhoneValidation.normalize("+62081234567890"))
        // Optional: empty is fine; invalid gives the field error.
        assertNull(AuthValidation.phone(""))
        assertNull(AuthValidation.phone("   "))
        assertTrue(AuthValidation.phone("12345")!!.inId.startsWith("Nomor HP belum valid"))
        assertEquals("", PhoneValidation.toRequest(" "))
        assertEquals("+6281234567890", PhoneValidation.toRequest("0812 3456 7890"))
    }

    @Test fun `legal text is split into headings and paragraphs`() {
        val blocks = legalBlocks("Pengantar.\n\n## 1. Akun\nBaris satu\nbaris dua.\n\nParagraf lain.\n## 2. Data\nIsi.")
        assertEquals(
            listOf(
                LegalBlock.Paragraph("Pengantar."),
                LegalBlock.Heading("1. Akun"),
                LegalBlock.Paragraph("Baris satu baris dua."),
                LegalBlock.Paragraph("Paragraf lain."),
                LegalBlock.Heading("2. Data"),
                LegalBlock.Paragraph("Isi."),
            ),
            blocks,
        )
        // The shipped texts (both languages) have headings and paragraphs.
        listOf(R.string.legal_terms_body, R.string.legal_privacy_body).forEach { id ->
            listOf(UiText.res(id).inId, UiText.res(id).inEn).forEach { body ->
                val b = legalBlocks(body)
                assertTrue(b.any { it is LegalBlock.Heading })
                assertTrue(b.any { it is LegalBlock.Paragraph })
            }
        }
    }

    @Test fun `the consent sentence holds both link texts in both languages`() {
        listOf("id", "en").forEach { lang ->
            val t = { id: Int -> if (lang == "en") UiText.res(id).inEn else UiText.res(id).inId }
            val terms = t(R.string.legal_terms_title)
            val privacy = t(R.string.legal_privacy_title)
            val sentence = if (lang == "en") UiText.res(R.string.auth_terms_consent, terms, privacy).inEn
            else UiText.res(R.string.auth_terms_consent, terms, privacy).inId
            assertTrue(sentence.contains(terms) && sentence.contains(privacy))
        }
    }

    @Test fun `verify and legal routes`() {
        assertEquals("verify-email?email=ibu%2Btest%40example.com&resend=true&sent=true", Routes.verifyEmail(" ibu+test@example.com ", resend = true))
        assertEquals("verify-email?email=a%40b.id&resend=false&sent=false", Routes.verifyEmail("a@b.id", resend = false, sent = false))
        assertEquals("legal?tab=1", Routes.legal(LEGAL_TAB_PRIVACY))
    }

    @Test fun `terms error asks to open the viewer first`() {
        assertTrue(termsError(accepted = false, opened = false)!!.inId.startsWith("Buka dan baca"))
        assertEquals("Setujui syarat dan ketentuan", termsError(accepted = false, opened = true)?.inId)
        assertNull(termsError(accepted = true, opened = true))
    }
}
