import cn.lanlan.sextant.Md4Digest;

/** MD4 标准向量自检："" / "a" / "abc" / 长串。 */
public class Md4Test {
    static String hex(byte[] b) {
        StringBuilder s = new StringBuilder();
        for (byte x : b) s.append(String.format("%02x", x));
        return s.toString();
    }

    static void check(String in, String want) {
        Md4Digest d = new Md4Digest();
        d.update(in.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        String got = hex(d.digest());
        System.out.println((got.equals(want) ? "PASS " : "FAIL ") + "\"" + in + "\" -> " + got);
    }

    public static void main(String[] a) {
        check("", "31d6cfe0d16ae931b73c59d7e0c089c0");
        check("a", "bde52cb31de33e46245e05fbdbd6fb24");
        check("abc", "a448017aaf21d8525fc10ae87aa6729d");
        check("message digest", "d9130a8164549fe818874806e1c7014b");
        check("abcdefghijklmnopqrstuvwxyz", "d79e1c308aa5bbcdeea8ed63df412da9");
        check("12345678901234567890123456789012345678901234567890123456789012345678901234567890",
                "e33b4ddc9c38f2199c3e7b164fcc0536");
        // 用户口令的 NT 哈希（NTLMv2 的第一步），密码 "Sextant@2026"
        Md4Digest d = new Md4Digest();
        d.update("Sextant@2026".getBytes(java.nio.charset.StandardCharsets.UTF_16LE));
        System.out.println("NT-hash(Sextant@2026) = " + hex(d.digest()));
    }
}
