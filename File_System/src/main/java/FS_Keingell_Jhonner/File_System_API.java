
package FS_Keingell_Jhonner;

import java.util.List;

public interface File_System_API {

    // ----- Inicialización -----
    void format(int sizeMB) throws Exception;
    void mount(String diskFile) throws Exception;

    // ----- Archivos -----
    int createFile(String path, int owner, int group, int perms) throws Exception;
    int deleteFile(String path, int user, int group) throws Exception;
    byte[] readFile(String path) throws Exception;
    void writeFile(String path, byte[] data, int user, int group) throws Exception;

    // ----- Directorios -----
    int createDirectory(String path, int owner, int group, int perms) throws Exception;
    int deleteDirectory(String path, boolean recursive, int currentUser, int currentGroup) throws Exception;
    List<DirectoryEntry> listDirectory(String path) throws Exception;

    // ----- Metadatos -----
    Inode getInode(String path) throws Exception;
    void chmod(String path, int perms) throws Exception;
    void chown(String path, String newOwner) throws Exception;
    void chgrp(String path, String newGroup) throws Exception;

    // ----- Archivos abiertos -----
    int open(String path, int user, int group) throws Exception;
    void close(String path) throws Exception;

    // ----- Utilidades -----
    String resolvePath(String path, String currentDir) throws Exception;
}
