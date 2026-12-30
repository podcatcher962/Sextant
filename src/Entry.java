/* Sextant - (c) 2026 Lanlan Eternal - MIT License, see LICENSE */
package cn.lanlan.sextant;

import java.io.File;

/** 列表里的一项。本地和远程共用，file 为 null 表示远程条目。 */
public class Entry {

    /** 本地文件；远程条目为 null。 */
    public final File file;
    /** 统一路径：本地是绝对路径，远程是「/a/b」这样的远程路径。 */
    public final String path;
    public final String name;
    public final boolean dir;
    public long size;
    public long mtime;
    /** 文件夹里直接有多少项（不进子目录），列表里「N 项」用；-1 = 没数过（不显示）。 */
    public int count = -1;
    /** 只在搜索结果里用：相对当前目录的位置，列表第二行显示。 */
    public String sub;

    public Entry(File f) {
        this.file = f;
        String n = f.getName();
        this.name = n.length() == 0 ? f.getAbsolutePath() : n;
        this.path = f.getAbsolutePath();
        this.dir = f.isDirectory();
        this.size = dir ? -1 : f.length();
        this.mtime = f.lastModified();
    }

    private Entry(String name, String path, boolean dir, long size, long mtime) {
        this.file = null;
        this.name = name;
        this.path = path;
        this.dir = dir;
        this.size = size;
        this.mtime = mtime;
    }

    /** 远程条目。 */
    public static Entry of(String name, String path, boolean dir, long size, long mtime) {
        return new Entry(name, path, dir, size, mtime);
    }

    public String path() {
        return path;
    }
}
