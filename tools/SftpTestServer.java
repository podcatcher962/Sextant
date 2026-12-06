import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Collections;

import org.apache.sshd.common.file.virtualfs.VirtualFileSystemFactory;
import org.apache.sshd.server.SshServer;
import org.apache.sshd.server.keyprovider.SimpleGeneratorHostKeyProvider;
import org.apache.sshd.sftp.server.SftpSubsystemFactory;

/**
 * 最小 SFTP 服务器，只为了实测 Sextant 的 SftpStore。
 * 账号 lan / sextant，端口 2222，根目录 %TEMP%\sftproot。
 */
public class SftpTestServer {

    public static void main(String[] a) throws Exception {
        int port = a.length > 0 ? Integer.parseInt(a[0]) : 2222;
        String root = a.length > 1 ? a[1]
                : Paths.get(System.getProperty("java.io.tmpdir"), "sftproot").toString();
        Path home = Paths.get(root).toAbsolutePath();
        java.nio.file.Files.createDirectories(home);

        SshServer sshd = SshServer.setUpDefaultServer();
        sshd.setHost("0.0.0.0");
        sshd.setPort(port);
        Path key = home.resolveSibling("sftpd_hostkey.ser");
        sshd.setKeyPairProvider(new SimpleGeneratorHostKeyProvider(key));
        sshd.setPasswordAuthenticator((user, pass, session) ->
                "lan".equals(user) && "sextant".equals(pass));
        sshd.setSubsystemFactories(
                Collections.singletonList(new SftpSubsystemFactory()));
        sshd.setFileSystemFactory(new VirtualFileSystemFactory(home));
        sshd.start();
        System.out.println("SFTP 起在 " + port + "，账号 lan / sextant，根 " + home);
        Thread.sleep(Long.MAX_VALUE);
    }
}
