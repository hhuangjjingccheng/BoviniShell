package com.jgl.bovinishell.keymanager;

import com.jgl.bovinishell.exception.ProgramException;
import com.jgl.bovinishell.exception.ServerException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * PKCS#11 硬件安全密钥服务与 SunPKCS11 桥接单元测试。
 */
class Pkcs11HardwareKeyServiceTest {

    @TempDir
    Path tempDir;

    @Test
    void testPkcs11UriParseAndBuildRoundtrip() {
        String uri = "pkcs11:///opt/homebrew/lib/libykcs11.dylib?slot=1#piv-ssh-auth";
        assertTrue(Pkcs11HardwareKeyService.isPkcs11Uri(uri));

        Pkcs11HardwareKeyService.Pkcs11Uri parsed = Pkcs11HardwareKeyService.parsePkcs11Uri(uri);
        assertEquals("/opt/homebrew/lib/libykcs11.dylib", parsed.libraryPath());
        assertEquals(1, parsed.slot());
        assertEquals("piv-ssh-auth", parsed.alias());

        String rebuilt = Pkcs11HardwareKeyService.buildPkcs11Uri(parsed.libraryPath(), parsed.slot(), parsed.alias());
        assertEquals(uri, rebuilt);

        // 测试省略别名与默认槽位
        String simpleUri = "pkcs11:///usr/lib/opensc-pkcs11.so";
        Pkcs11HardwareKeyService.Pkcs11Uri parsedSimple = Pkcs11HardwareKeyService.parsePkcs11Uri(simpleUri);
        assertEquals("/usr/lib/opensc-pkcs11.so", parsedSimple.libraryPath());
        assertEquals(0, parsedSimple.slot());
        assertEquals("", parsedSimple.alias());

        assertFalse(Pkcs11HardwareKeyService.isPkcs11Uri("/Users/test/.ssh/id_rsa"));
        assertFalse(Pkcs11HardwareKeyService.isPkcs11Uri(null));
        assertThrows(ProgramException.class, () -> Pkcs11HardwareKeyService.parsePkcs11Uri("invalid://uri"));
        assertThrows(ProgramException.class, () -> Pkcs11HardwareKeyService.buildPkcs11Uri("", 0, ""));
    }

    @Test
    void testDefaultCandidateLibrariesForDifferentOperatingSystems() {
        List<Path> mac = Pkcs11HardwareKeyService.defaultCandidateLibraries("Mac OS X");
        assertFalse(mac.isEmpty());
        assertTrue(mac.stream().anyMatch(p -> p.toString().contains("libykcs11.dylib") || p.toString().contains("opensc-pkcs11")));

        List<Path> win = Pkcs11HardwareKeyService.defaultCandidateLibraries("Windows 11");
        assertFalse(win.isEmpty());
        assertTrue(win.stream().anyMatch(p -> p.toString().endsWith(".dll")));

        List<Path> linux = Pkcs11HardwareKeyService.defaultCandidateLibraries("Linux");
        assertFalse(linux.isEmpty());
        assertTrue(linux.stream().anyMatch(p -> p.toString().endsWith(".so")));
    }

    @Test
    void testDiscoverLibrariesOnlyReturnsExistingReadableFiles() throws Exception {
        Path fakeLib = tempDir.resolve("libmock-pkcs11.dylib");
        Files.writeString(fakeLib, "mock pkcs11 binary content");

        Path nonExisting = tempDir.resolve("libnot-found.so");
        List<Path> discovered = Pkcs11HardwareKeyService.discoverLibraries(List.of(fakeLib, nonExisting));

        assertEquals(1, discovered.size());
        assertEquals(fakeLib, discovered.get(0));
    }

    @Test
    void testBuildSunPkcs11ConfigNormalizesWindowsSeparators() {
        String winPath = "C:\\Program Files\\OpenSC\\opensc-pkcs11.dll";
        String config = Pkcs11HardwareKeyService.buildSunPkcs11Config(winPath, 2);

        assertNotNull(config);
        assertTrue(config.contains("name = BoviniHsm"));
        assertTrue(config.contains("library = \"C:/Program Files/OpenSC/opensc-pkcs11.dll\""));
        assertTrue(config.contains("slotListIndex = 2"));
    }

    @Test
    void testLoadHardwareKeysRejectsNonExistingDriverSafely() {
        Pkcs11HardwareKeyService.Pkcs11Uri notFound = new Pkcs11HardwareKeyService.Pkcs11Uri(
                tempDir.resolve("non-existing-pkcs11.so").toString(), 0, "");
        char[] pin = "123456".toCharArray();

        ServerException ex = assertThrows(ServerException.class,
                () -> Pkcs11HardwareKeyService.loadHardwareKeys(notFound, pin));
        assertTrue(ex.getMessage().contains("PKCS#11 驱动库不存在"));
    }
}
