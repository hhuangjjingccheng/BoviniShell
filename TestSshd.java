import org.apache.sshd.client.SshClient;
import org.apache.sshd.client.session.ClientSession;
import org.apache.sshd.common.keyprovider.FileKeyPairProvider;
import java.nio.file.Paths;
public class TestSshd {
    public static void main(String[] args) throws Exception {
        SshClient client = SshClient.setUpDefaultClient();
        client.start();
        ClientSession session = client.connect("root", "1.1.1.1", 22).verify().getSession();
        FileKeyPairProvider provider = new FileKeyPairProvider(Paths.get("/tmp/id_rsa"));
        session.setKeyIdentityProvider(provider);
    }
}
