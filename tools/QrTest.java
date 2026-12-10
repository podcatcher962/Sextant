/* 只用于验证 Qr.java：输出矩阵，交给 Python 渲染 + OpenCV 解码 */
public class QrTest {
    public static void main(String[] a) {
        String text = a.length > 0 ? a[0] : "http://192.168.1.100:8080/t/ABCDEF0123456789";
        try {
            boolean[][] m = cn.lanlan.sextant.Qr.encode(text);
            System.out.println("SIZE " + m.length);
            for (boolean[] row : m) {
                StringBuilder sb = new StringBuilder();
                for (boolean b : row) sb.append(b ? '1' : '0');
                System.out.println(sb);
            }
        } catch (Throwable t) {
            System.out.println("FAIL " + t);
        }
    }
}
