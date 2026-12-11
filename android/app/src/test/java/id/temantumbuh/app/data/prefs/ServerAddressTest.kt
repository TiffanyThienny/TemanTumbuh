package id.temantumbuh.app.data.prefs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ServerAddressTest {
    @Test fun `adds http and keeps the port`() =
        assertEquals("http://192.168.1.10:8090", ServerAddress.normalize(" 192.168.1.10:8090 "))

    @Test fun `drops path and trailing slash`() =
        assertEquals("http://192.168.1.10:8090", ServerAddress.normalize("http://192.168.1.10:8090/api/v1/"))

    @Test fun `accepts https host names`() =
        assertEquals("https://api.example.com", ServerAddress.normalize("https://api.example.com"))

    @Test fun `refuses other schemes, bad ports, credentials and blanks`() {
        assertNull(ServerAddress.normalize(""))
        assertNull(ServerAddress.normalize("ftp://192.168.1.10"))
        assertNull(ServerAddress.normalize("192.168.1.10:99999"))
        assertNull(ServerAddress.normalize("192.168.1.10:"))
        assertNull(ServerAddress.normalize("http://user:pw@192.168.1.10"))
        assertNull(ServerAddress.normalize("192.168.1 .10"))
    }
}
