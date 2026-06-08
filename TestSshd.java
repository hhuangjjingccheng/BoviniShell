import org.apache.sshd.sftp.client.SftpClient.Attributes;
import org.apache.sshd.sftp.client.SftpClient.DirEntry;
public class TestSshd {
    public static void main(String[] args) {
        java.lang.reflect.Method[] methods = Attributes.class.getMethods();
        for(java.lang.reflect.Method m : methods) {
            System.out.println(m.getName() + " : " + m.getReturnType().getName());
        }
    }
}
