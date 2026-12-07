import jcifs.CIFSContext;
import jcifs.config.BaseConfiguration;
import jcifs.context.BaseContext;
import jcifs.smb.NtlmPasswordAuthenticator;
import jcifs.smb.SmbFile;

/** 用 Sextant 里同款 jcifs-ng 连一次，把真实异常打出来。 */
public class SmbProbe {
    public static void main(String[] a) throws Exception {
        String url = a.length > 0 ? a[0] : "smb://192.168.0.105/sextant/";
        String user = a.length > 1 ? a[1] : "sextant";
        String pass = a.length > 2 ? a[2] : "Sextant@2026";
        for (boolean signPref : new boolean[]{false, true}) {
            System.out.println("===== signingPreferred=" + signPref + " =====");
            try {
                BaseConfiguration cfg = new BaseConfiguration(signPref);
                CIFSContext ctx = new BaseContext(cfg)
                        .withCredentials(new NtlmPasswordAuthenticator("", user, pass));
                SmbFile f = new SmbFile(url, ctx);
                SmbFile[] fs = f.listFiles();
                System.out.println("OK files=" + (fs == null ? -1 : fs.length));
                if (fs != null) for (SmbFile s : fs) System.out.println("  " + s.getName() + " dir=" + s.isDirectory());
            } catch (Throwable e) {
                System.out.println("FAIL " + e.getClass().getName() + ": " + e.getMessage());
                Throwable c = e.getCause();
                while (c != null) {
                    System.out.println("  cause: " + c.getClass().getName() + ": " + c.getMessage());
                    c = c.getCause();
                }
                StackTraceElement[] st = e.getStackTrace();
                for (int i = 0; i < Math.min(4, st.length); i++) System.out.println("    at " + st[i]);
            }
        }
    }
}
