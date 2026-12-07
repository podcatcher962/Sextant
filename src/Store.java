/* Sextant - (c) 2026 Lanlan Eternal - MIT License, see LICENSE */
package cn.lanlan.sextant;

import java.io.File;
import java.util.List;

/**
 * 一个网络存储。四个实现各自处理自己的协议，上层只认这七个动作。
 *
 * 路径统一用「/」开头的远程路径，不带主机名，比如 /photo/2024/a.jpg。
 * 目录列表里的名字不带路径，方便直接显示。
 */
public interface Store {

    /** 列目录。返回项按「文件夹在前」排好序由上层做，这里不排。 */
    List<Entry> list(String dir) throws Exception;

    /** 下载到本地文件。 */
    void get(String path, File dst, Prog p) throws Exception;

    /** 上传本地文件到远程路径。 */
    void put(File src, String path, Prog p) throws Exception;

    void mkdir(String path) throws Exception;

    void rm(String path, boolean dir) throws Exception;

    /** 改名 / 移动。to 是完整目标路径。 */
    void mv(String from, String to) throws Exception;

    void close();

    interface Prog {
        void at(long done, long total);
    }

    /** 按类型开一个。连不上会抛异常，调用方负责提示。 */
    final class Open {
        public static Store of(Remote r) throws Exception {
            switch (r.type) {
                case Remote.SMB:
                    return new SmbStore(r);
                case Remote.DAV:
                    return new DavStore(r);
                case Remote.FTP:
                    return new FtpStore(r);
                case Remote.SFTP:
                    return new SftpStore(r);
                default:
                    throw new Exception(L.t("不认识的类型：", "Unknown type: ") + r.type);
            }
        }
    }
}
