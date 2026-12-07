import jcifs.CIFSContext;
import jcifs.config.BaseConfiguration;
import jcifs.context.BaseContext;
import jcifs.smb.NtlmPasswordAuthenticator;
import jcifs.smb.SmbFile;

/** 探针：读 min/max version，看是参数问题还是首次初始化问题。 */
public class SmbProbe2 {
    public static void main(String[] a) throws Exception {
        boolean signPref = a.length > 0 && "true".equals(a[0]);
        System.out.println("signPref=" + signPref);
        try {
            BaseConfiguration cfg = new BaseConfiguration(signPref);
            System.out.println("  min=" + cfg.getMinimumVersion() + " max=" + cfg.getMaximumVersion()
                    + " signingEnforced=" + cfg.isSigningEnforced());
            CIFSContext ctx = new BaseContext(cfg)
                    .withCredentials(new NtlmPasswordAuthenticator("", "sextant", "Sextant@2026"));
            SmbFile f = new SmbFile("smb://192.168.0.105/sextant/", ctx);
            SmbFile[] fs = f.listFiles();
            System.out.println("RESULT OK files=" + (fs == null ? -1 : fs.length));
        } catch (Throwable e) {
            System.out.println("RESULT FAIL " + e);
            Throwable c = e.getCause();
            int n = 0;
            while (c != null && c != e && n++ < 4) { System.out.println("  cause " + c); c = c.getCause(); }
        }
    }
}
