package com.gabrielifrim.cale.core.shizuku;

interface IShizukuFsService {
    String listDirectoryJson(String path, boolean includeHidden) = 1;
    boolean createDirectory(String path) = 2;
    boolean renamePath(String src, String dst) = 3;
    boolean deleteRecursive(String path) = 4;
    boolean copyFile(String src, String dst) = 5;
    void destroy() = 16777114;
}
