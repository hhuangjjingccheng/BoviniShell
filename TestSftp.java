import org.apache.sshd.sftp.client.SftpClient;
import java.lang.reflect.Method;
public class TestSftp {
    public static void main(String[] args) {
        for(Method m : SftpClient.Attributes.class.getMethods()) {
            if(m.getName().toLowerCase().contains("perm")) {
                System.out.println(m);
            }
        }
    }
}
