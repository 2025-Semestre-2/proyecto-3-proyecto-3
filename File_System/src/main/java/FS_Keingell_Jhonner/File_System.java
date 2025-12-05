package FS_Keingell_Jhonner;

import FS_Keingell_Jhonner.Disk.DiskDriver;
import java.awt.Desktop;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.HashMap;


/**
 * File_System - implementación principal del File System (métodos core).
 * Nota: asume que DiskDriver trabaja con números de bloque ABSOLUTOS
 * (0..totalBlocks-1). El Bitmap también indexa bloques absolutos.
 */
public class File_System implements File_System_API {

    // constantes
    public static final int INODE_BYTE_SIZE = 128;

    public Superblock sb;
    public Bitmap bitmap;
    public DiskDriver disk;
    private Map<Integer, Inode> inodeTable = new HashMap<>();
    public Inode[] inodes;    // tabla de inodes en memoria
    private Map<Integer, OpenFile> openFiles = new HashMap<>();
    private int nextFd = 1;
    private Map<String, TempOpenFile> openedExternalFiles = new HashMap<>();


    public File_System() {}

    @Override
    public void format(int sizeMB) {
        // no usado (format lo hicimos en DiskFormatter)
        System.out.println("[STUB] format FS de " + sizeMB + "MB");
    }

    @Override
    public void mount(String diskFile) throws Exception {
        // 1. Abrir disco
        disk = new DiskDriver(diskFile, 1024, false);

        // 2. Leer superblock
        byte[] block0 = disk.readBlock(0);
        sb = Superblock.fromBytes(block0);

        // 3. Inicializar memoria
        inodes = new Inode[sb.inodesReserved];  // importante: reservar arreglo

        // 4. Cargar bitmap correctamente (devuelve objeto Bitmap)
        bitmap = loadBitmap(disk, sb);

        // 5. Cargar tabla de inodes desde disco
        loadInodes();

        System.out.println("=== MOUNT COMPLETADO ===");
    }

    // *****************************
    // Métodos interface (stubs por ahora)
    // *****************************
    @Override
    public int createFile(String path, int owner, int group, int perms) {
        try {
            if (!path.startsWith("/"))
                throw new Exception("Ruta debe ser absoluta");

            String parentPath = path.substring(0, path.lastIndexOf("/"));
            String name = path.substring(path.lastIndexOf("/") + 1);

            if (parentPath.isEmpty()) parentPath = "/";

            int parentInode = getInodeNumberFromPath(parentPath);
            Inode parent = inodes[parentInode];

            if (!parent.isDirectory)
                throw new Exception("Padre no es directorio");

            // añadir inode
            int ino = allocateInode(false, owner, group, perms);

            // el archivo comienza vacío
            inodes[ino].size = 0;
            writeInode(ino);

            // agregar entrada al directorio padre
            List<DirectoryEntry> entries = readDirectory(parentInode);
            entries.add(new DirectoryEntry(name, ino));
            writeDirectory(parentInode, entries);

            return ino;

        } catch (Exception e) {
            e.printStackTrace();
            return -1;
        }
    }


    @Override
    public int deleteFile(String path, int user, int group) {
        try {
            int ino = getInodeNumberFromPath(path);

            Inode inode = inodes[ino];
            if (!checkPermission(inodes[ino], 2, user, group)) { // 2 = write
                throw new Exception("Permiso denegado para escribir");
            }
            if (inode.isDirectory)
                throw new Exception("deleteFile: es un directorio");

            // liberar bloques
            freeBlocksOfInode(inode);

            // eliminar inode
            inodes[ino] = null;
            saveInodes();

            // borrar entrada del directorio padre
            String parentPath = path.substring(0, path.lastIndexOf("/"));
            if (parentPath.isEmpty()) parentPath = "/";
            String name = path.substring(path.lastIndexOf("/") + 1);

            int parentIno = getInodeNumberFromPath(parentPath);
            List<DirectoryEntry> entries = readDirectory(parentIno);

            entries.removeIf(e -> e.name.equals(name));
            writeDirectory(parentIno, entries);

            return 0;

        } catch (Exception e) {
            e.printStackTrace();
            return -1;
        }
    }


    @Override
    public byte[] readFile(String path) {
        try {
            int ino = getInodeNumberFromPath(path);
            return readDataFromInode(ino);
        } catch (Exception e) {
            e.printStackTrace();
            return null;
        }
    }

    @Override
    public void writeFile(String path, byte[] data, int user, int group) {
        try {
            int ino = getInodeNumberFromPath(path);
            Inode inode = inodes[ino];
            if (!checkPermission(inodes[ino], 2, user, group)) { // 2 = write
                throw new Exception("Permiso denegado para escribir");
            }
            if (inode.isDirectory)
                throw new Exception("No puede escribir sobre un directorio");
            
            // si está abierto, escribir en buffer
            for (OpenFile of : openFiles.values()) {
                if (of.inodeNumber == ino) {
                    System.out.println("Yes");
                    of.buffer.write(data);
                    return;
                }
            }

            writeDataToInode(ino, data);

        } catch (Exception e) {
            e.printStackTrace();
        }
    }


    @Override
    public int createDirectory(String path, int owner, int group, int perms) {
        try {
            if (!path.startsWith("/"))
                throw new Exception("Ruta debe ser absoluta");

            String parentPath = path.substring(0, path.lastIndexOf("/"));
            String name = path.substring(path.lastIndexOf("/") + 1);

            if (parentPath.isEmpty()) parentPath = "/";

            int parentInode = getInodeNumberFromPath(parentPath);
            Inode parent = inodes[parentInode];

            if (!parent.isDirectory)
                throw new Exception("Padre no es directorio");

            // 1) asignar inode para el nuevo directorio
            int newInode = allocateInode(true, owner, group, perms);

            // 2) escribir contenido inicial
            List<DirectoryEntry> entries = new ArrayList<>();
            entries.add(new DirectoryEntry(".", newInode));
            entries.add(new DirectoryEntry("..", parentInode));

            writeDirectory(newInode, entries);

            // 3) agregar entrada en el directorio padre
            List<DirectoryEntry> parentEntries = readDirectory(parentInode);
            parentEntries.add(new DirectoryEntry(name, newInode));
            writeDirectory(parentInode, parentEntries);

            return newInode;

        } catch (Exception e) {
            e.printStackTrace();
            return -1;
        }
    }


    @Override
    public int deleteDirectory(String path, boolean recursive, int currentUser, int currentGroup) {
        try {
            int ino = getInodeNumberFromPath(path);
            Inode inode = inodes[ino];

            if (!inode.isDirectory)
                throw new Exception("deleteDirectory: no es un directorio");

            // 1️⃣ Verificar permisos sobre el directorio que vamos a borrar
            if (!checkPermission(inode, 2 | 1, currentUser, currentGroup)) // write + execute
                throw new Exception("Permiso denegado: no se puede eliminar este directorio");

            List<DirectoryEntry> entries = readDirectory(ino);
            // eliminar "." y ".."
            entries.removeIf(e -> e.name.equals(".") || e.name.equals(".."));

            if (!entries.isEmpty() && !recursive)
                throw new Exception("Directorio no vacío y recursive=false");

            // 2️⃣ eliminar recursivamente
            for (DirectoryEntry e : entries) {
                Inode child = inodes[e.inode];

                if (child.isDirectory) {
                    deleteDirectory(path + "/" + e.name, true, currentUser, currentGroup);
                } else {
                    // chequear permisos antes de eliminar archivo
                    if (!checkPermission(child, 2, currentUser, currentGroup)) // write
                        throw new Exception("Permiso denegado para borrar archivo " + e.name);

                    deleteFile(path + "/" + e.name,currentUser, currentGroup);
                }
            }

            // 3️⃣ liberar inode del directorio
            freeBlocksOfInode(inode);
            freeInode(ino);

            // 4️⃣ eliminar entrada del padre
            String parentPath = path.substring(0, path.lastIndexOf("/"));
            if (parentPath.isEmpty()) parentPath = "/";
            String name = path.substring(path.lastIndexOf("/") + 1);

            int parentIno = getInodeNumberFromPath(parentPath);
            List<DirectoryEntry> parentEntries = readDirectory(parentIno);

            // chequear permisos sobre el directorio padre antes de modificarlo
            Inode parentInode = inodes[parentIno];
            if (!checkPermission(parentInode, 2 | 1, currentUser, currentGroup))
                throw new Exception("Permiso denegado: no se puede modificar el directorio padre");

            parentEntries.removeIf(e -> e.name.equals(name));
            writeDirectory(parentIno, parentEntries);

            return 0;

        } catch (Exception e) {
            e.printStackTrace();
            return -1;
        }
    }

    @Override
    public List<DirectoryEntry> listDirectory(String path) {
        try {
            int ino = getInodeNumberFromPath(path);
            return readDirectory(ino);
        } catch (Exception e) {
            e.printStackTrace();
            return new ArrayList<>();
        }
    }


    @Override
    public Inode getInode(String path) {
        try {
            int ino = getInodeNumberFromPath(path);
            return inodes[ino];
        } catch (Exception e) {
            e.printStackTrace();
            return null;
        }
    }

    @Override
    public void chmod(String path, int perms) {
        try {
            int ino = getInodeNumberFromPath(path);
            inodes[ino].permissions = perms;
            writeInode(ino);
        } catch(Exception e){ e.printStackTrace(); }
    }

    @Override
    public void chown(String path, String newOwner) {
        try {
            int ino = getInodeNumberFromPath(path);
            inodes[ino].owner = Integer.parseInt(newOwner);
            writeInode(ino);
        } catch(Exception e){ e.printStackTrace(); }
    }

    @Override
    public void chgrp(String path, String newGroup) {
        try {
            int ino = getInodeNumberFromPath(path);
            inodes[ino].group = Integer.parseInt(newGroup);
            writeInode(ino);
        } catch(Exception e){ e.printStackTrace(); }
    }


    @Override
    public int open(String path, int user, int group) throws Exception {
        int ino = getInodeNumberFromPath(path);
        Inode inode = inodes[ino];

        if (!checkPermission(inode, 2, user, group))
            throw new Exception("Permiso denegado para escribir");

        if (inode.isDirectory)
            throw new Exception("No se puede abrir un directorio");

        int fd = nextFd++;

        OpenFile of = new OpenFile(ino);

        // Cargar contenido existente al buffer, así la edición reemplaza bien
        byte[] oldContent = readDataFromInode(ino);
        if (oldContent != null)
            of.buffer.write(oldContent);

        openFiles.put(fd, of);
        return fd;
    }

    @Override
    public void close(String path) throws Exception {
        int ino = getInodeNumberFromPath(path);
        OpenFile openFile = null;

        for (Map.Entry<Integer, OpenFile> entry : openFiles.entrySet()) {
            if (entry.getValue().inodeNumber == ino) {
                openFile = entry.getValue();
                openFiles.remove(entry.getKey());
                break;
            }
        }

        if (openFile != null) {
            // escribir contenido del buffer al disco
            if (openFile.buffer.size() > 0) {
                writeDataToInode(ino, openFile.buffer.toByteArray());
            }
        }
    }


    // clase helper
    private class OpenFile {
        int inodeNumber;
        int offset;
        ByteArrayOutputStream buffer;

        OpenFile(int inodeNumber) {
            this.inodeNumber = inodeNumber;
            this.offset = 0;
            this.buffer = new ByteArrayOutputStream();
        }
    }



    @Override
    public String resolvePath(String path, String currentDir) {
        return (path.startsWith("/")) ? path : currentDir + "/" + path;
    }

    // -------------------------
    // INODES: cargar/escribir/alloc/free
    // -------------------------
    public void loadInodes() throws Exception {
        if (sb == null) throw new IllegalStateException("FS no montado");

        // inicializar arreglo si es null (seguro)
        if (inodes == null || inodes.length != sb.inodesReserved) {
            inodes = new Inode[sb.inodesReserved];
        }

        int totalBytes = sb.inodeBlocks * sb.blockSize;
        byte[] buffer = new byte[totalBytes];

        int offset = 0;
        for (int i = 0; i < sb.inodeBlocks; i++) {
            byte[] block = disk.readBlock(sb.inodeStart + i);
            System.arraycopy(block, 0, buffer, offset, sb.blockSize);
            offset += sb.blockSize;
        }

        // parsear inodes uno por uno
        int totalInodes = sb.inodesReserved;
        for (int i = 0; i < totalInodes; i++) {
            int start = i * INODE_BYTE_SIZE;
            if (start + INODE_BYTE_SIZE > buffer.length) break;
            byte[] slice = new byte[INODE_BYTE_SIZE];
            System.arraycopy(buffer, start, slice, 0, INODE_BYTE_SIZE);

            // chequeo: si el slice está todo 0 -> inode null
            boolean allZero = true;
            for (int j = 0; j < INODE_BYTE_SIZE; j++) {
                if (slice[j] != 0) { allZero = false; break; }
            }
            if (allZero) {
                inodes[i] = null;
            } else {
                inodes[i] = Inode.fromBytes(slice);
            }
        }
    }

    /**
     * Escribe un solo inode en disco (optimización para no reescribir toda la tabla).
     */
    public void writeInode(int ino) throws Exception {
        if (sb == null) throw new IllegalStateException("FS no montado");
        if (ino < 0 || ino >= sb.inodesReserved) throw new IllegalArgumentException("inode inválido");

        int startByte = ino * INODE_BYTE_SIZE;
        int startBlock = sb.inodeStart + (startByte / sb.blockSize);
        int offsetInBlock = startByte % sb.blockSize;

        byte[] inodeBytes = new byte[INODE_BYTE_SIZE];
        if (inodes[ino] != null) {
            byte[] tmp = inodes[ino].toBytes();
            System.arraycopy(tmp, 0, inodeBytes, 0, Math.min(tmp.length, INODE_BYTE_SIZE));
        } // else deja 0s

        // si el inode cabe enteramente en un bloque, leer-modificar-escribir ese bloque
        if (offsetInBlock + INODE_BYTE_SIZE <= sb.blockSize) {
            byte[] block = disk.readBlock(startBlock);
            System.arraycopy(inodeBytes, 0, block, offsetInBlock, INODE_BYTE_SIZE);
            disk.writeBlock(startBlock, block);
        } else {
            // cruza al siguiente bloque(s): debemos escribir por partes
            int remaining = INODE_BYTE_SIZE;
            int written = 0;
            int blockIdx = startBlock;
            int off = offsetInBlock;
            while (remaining > 0) {
                byte[] block = disk.readBlock(blockIdx);
                int toCopy = Math.min(remaining, sb.blockSize - off);
                System.arraycopy(inodeBytes, written, block, off, toCopy);
                disk.writeBlock(blockIdx, block);

                remaining -= toCopy;
                written += toCopy;
                blockIdx++;
                off = 0; // subsiguientes inicios en byte 0
            }
        }
    }

    public void saveInodes() throws Exception {
        if (sb == null) throw new IllegalStateException("FS no montado");
        if (inodes == null) throw new IllegalStateException("Tabla de inodes no inicializada");

        int totalBytes = sb.inodeBlocks * sb.blockSize;
        byte[] buffer = new byte[totalBytes]; // inicializado a 0

        // Serializar cada inode en su offset
        for (int i = 0; i < sb.inodesReserved && (i * INODE_BYTE_SIZE + INODE_BYTE_SIZE) <= buffer.length; i++) {
            if (inodes[i] != null) {
                byte[] inodeBytes = inodes[i].toBytes();
                int start = i * INODE_BYTE_SIZE;
                System.arraycopy(inodeBytes, 0, buffer, start, Math.min(inodeBytes.length, INODE_BYTE_SIZE));
            }
        }

        // Escribir bloques al disco
        int offset = 0;
        for (int b = 0; b < sb.inodeBlocks; b++) {
            byte[] block = new byte[sb.blockSize];
            int toCopy = Math.min(sb.blockSize, buffer.length - offset);
            System.arraycopy(buffer, offset, block, 0, toCopy);
            disk.writeBlock(sb.inodeStart + b, block);
            offset += toCopy;
        }
    }

    public int allocateInode(boolean asDirectory, int owner, int group, int perms) throws Exception {
        for (int i = 0; i < inodes.length; i++) {
            if (inodes[i] == null) {
                Inode node = new Inode();
                node.isDirectory = asDirectory;
                node.owner = owner;
                node.group = group;
                node.permissions = perms;
                node.size = 0;
                node.ctime = System.currentTimeMillis();
                node.mtime = node.ctime;
                inodes[i] = node;
                // persistir inmediatamente la tabla de inodes
                saveInodes();
                return i; // devuelvo número de inode
            }
        }
        throw new Exception("No inodes disponibles");
    }

    public void freeInode(int ino) throws Exception {
        if (ino < 0 || ino >= inodes.length) throw new IllegalArgumentException("inode inválido");
        inodes[ino] = null;
        saveInodes();
    }

    // -------------------------
    // Directorios (simplificado: un bloque directo por directorio)
    // -------------------------
    public void writeDirectory(int inodeNumber, List<DirectoryEntry> entries) throws Exception {
        if (sb == null) throw new IllegalStateException("FS no montado");
        Inode ino = inodes[inodeNumber];
        if (ino == null) throw new Exception("inode no existe");
        if (!ino.isDirectory) throw new Exception("Inode no es directorio");

        int block = ino.direct[0];

        // asignar bloque si no existe
        if (block == -1) {
            block = allocateBlock(); // usa allocator que marca bitmap y persiste
            ino.direct[0] = block;
            writeInode(inodeNumber); // persistir inode con su pointer
        }

        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        for (DirectoryEntry e : entries) {
            baos.write(e.toBytes());
        }

        byte[] finalBytes = baos.toByteArray();
        if (finalBytes.length > sb.blockSize) {
            throw new Exception("Directorio demasiado grande (overflow)");
        }

        byte[] blockData = new byte[sb.blockSize];
        System.arraycopy(finalBytes, 0, blockData, 0, finalBytes.length);

        disk.writeBlock(block, blockData); // block es absoluto
    }

    public List<DirectoryEntry> readDirectory(int inodeNumber) throws Exception {
        if (sb == null) throw new IllegalStateException("FS no montado");
        Inode ino = inodes[inodeNumber];
        if (ino == null) throw new Exception("inode no existe");
        if (!ino.isDirectory) throw new Exception("Inode " + inodeNumber + " no es directorio");

        List<DirectoryEntry> list = new ArrayList<>();
        int block = ino.direct[0];
        if (block < 0) return list; // vacío

        byte[] data = disk.readBlock(block);
        int offset = 0;
        int blockSize = sb.blockSize;

        while (offset + 2 <= blockSize) {  // al menos cabe nameLen
            if (offset + 2 > blockSize) break;
            ByteBuffer bb = ByteBuffer.wrap(data);
            bb.position(offset);

            int nameLen = bb.getShort() & 0xFFFF;
            if (nameLen == 0) break; // fin

            // validar límites
            if (offset + 2 + nameLen + 4 > blockSize) {
                System.out.println("Entrada corrupta o fuera de rango. Fin del directorio.");
                break;
            }

            byte[] nameBytes = new byte[nameLen];
            bb.get(nameBytes);
            int inode = bb.getInt();

            list.add(new DirectoryEntry(new String(nameBytes, "UTF-8"), inode));
            offset += 2 + nameLen + 4;
        }

        return list;
    }

    // -------------------------
    // BITMAP helpers (usa Bitmap objeto)
    // -------------------------
    public Bitmap loadBitmap(DiskDriver dd, Superblock sb) throws Exception {
        int totalBytes = (sb.totalBlocks + 7) / 8;
        byte[] bitmapData = new byte[totalBytes];

        int offset = 0;
        for (int i = 0; i < sb.bitmapBlocks; i++) {
            byte[] block = dd.readBlock(sb.bitmapStart + i);
            int toCopy = Math.min(sb.blockSize, totalBytes - offset);
            System.arraycopy(block, 0, bitmapData, offset, toCopy);
            offset += toCopy;
        }

        return new Bitmap(bitmapData, sb.totalBlocks);
    }

    public void saveBitmap(DiskDriver dd, Superblock sb, Bitmap bitmap) throws Exception {
        byte[] raw = bitmap.getRaw();

        int offset = 0;
        for (int i = 0; i < sb.bitmapBlocks; i++) {
            byte[] block = new byte[sb.blockSize];
            int toCopy = Math.min(sb.blockSize, raw.length - offset);
            System.arraycopy(raw, offset, block, 0, toCopy);
            dd.writeBlock(sb.bitmapStart + i, block);
            offset += toCopy;
            if (offset >= raw.length) break;
        }
    }

    // allocate a free block (returns ABSOLUTE block index)
    private int allocateBlock() throws Exception {
        if (bitmap == null) throw new IllegalStateException("bitmap no cargado");
        int b = bitmap.findFree();
        if (b < 0) throw new Exception("No hay bloques libres");
        bitmap.setUsed(b);
        saveBitmap(this.disk, sb, bitmap);
        return b; // b es bloque absoluto
    }

    private void freeBlock(int blockIndex) throws Exception {
        if (bitmap == null) throw new IllegalStateException("bitmap no cargado");
        bitmap.setFree(blockIndex);
        saveBitmap(this.disk, sb, bitmap);
    }

/**
 * Escribe datos en el inode starting at 'writeOffset'.
 * - Si writeOffset == 0 -> sobrescribe completamente (como antes).
 * - Si 0 < writeOffset < inode.size -> sobrescribe a partir de ese offset.
 * - Si writeOffset == inode.size -> append.
 * - Si writeOffset > inode.size -> rellena hueco con ceros y luego escribe.
 */
public void writeDataToInode(int ino, byte[] data, int writeOffset) throws Exception {
    if (ino < 0 || ino >= inodes.length) throw new IllegalArgumentException("inode inválido");
    Inode inode = inodes[ino];
    if (inode == null) throw new Exception("inode no existe");
    if (inode.isDirectory) throw new Exception("No puede escribir sobre un directorio");

    int blockSize = sb.blockSize;

    // 1) Leer contenido existente si es necesario (para append/offset)
    byte[] finalData;
    if (writeOffset == 0) {
        // sobrescribir desde cero: finalData = data
        finalData = data;
    } else {
        byte[] existing = readDataFromInode(ino); // retorna inode.size bytes
        int newSize = Math.max(existing.length, writeOffset + data.length);
        finalData = new byte[newSize];

        // copiar lo existente hasta el punto requerido
        System.arraycopy(existing, 0, finalData, 0, existing.length);

        // si writeOffset > existing.length, la región intermedia queda en 0s (ya lo es)

        // copiar los nuevos bytes en la posición writeOffset
        System.arraycopy(data, 0, finalData, writeOffset, data.length);
    }

    // 2) Liberar bloques previos del inode (si existían)
    freeBlocksOfInode(inode);

    // 3) Calcular bloques requeridos y escribir en disco (directos + indirecto)
    int requiredBlocks = (finalData.length + blockSize - 1) / blockSize;
    int directCap = inode.direct.length;
    int entriesPerIndirectBlock = blockSize / 4;

    int offset = 0;
    int i = 0;
    for (; i < Math.min(requiredBlocks, directCap); i++) {
        int b = allocateBlock(); // b = bloque absoluto
        byte[] block = new byte[blockSize];
        int toCopy = Math.min(blockSize, finalData.length - offset);
        System.arraycopy(finalData, offset, block, 0, toCopy);
        disk.writeBlock(b, block);
        inode.direct[i] = b;
        offset += toCopy;
    }

    // indirecto simple si hace falta
    if (i < requiredBlocks) {
        int indirectBlock = allocateBlock();
        inode.indirect = indirectBlock;

        int[] ptrs = new int[entriesPerIndirectBlock];
        Arrays.fill(ptrs, -1);

        int j = 0;
        for (; i < requiredBlocks; i++, j++) {
            int b = allocateBlock();
            ptrs[j] = b;
            byte[] block = new byte[blockSize];
            int toCopy = Math.min(blockSize, finalData.length - offset);
            System.arraycopy(finalData, offset, block, 0, toCopy);
            disk.writeBlock(b, block);
            offset += toCopy;
        }

        // Serializar punteros al bloque indirecto (resto quedará como -1 -> 0xFF..)
        ByteBuffer bb = ByteBuffer.allocate(blockSize);
        for (int k = 0; k < ptrs.length; k++) bb.putInt(ptrs[k]);
        disk.writeBlock(indirectBlock, bb.array());
    }

    // 4) actualizar tamaño y timestamps
    inode.size = finalData.length;
    inode.mtime = System.currentTimeMillis();

    // persistir inodo
    saveInodes();
}

/** Conveniencia: comportamiento antiguo (sobrescribe) */
public void writeDataToInode(int ino, byte[] data) throws Exception {
    writeDataToInode(ino, data, 0);
}

    // libera todos los bloques asociados a un inode (directos + indirecto)
    private void freeBlocksOfInode(Inode inode) throws Exception {
        int blockSize = sb.blockSize;
        // directos
        for (int k = 0; k < inode.direct.length; k++) {
            int b = inode.direct[k];
            if (b >= 0) {
                freeBlock(b);
                inode.direct[k] = -1;
            }
        }
        // indirecto
        if (inode.indirect >= 0) {
            // leer bloque indirecto que contiene ints (punteros absolutos)
            byte[] iblock = disk.readBlock(inode.indirect);
            ByteBuffer bb = ByteBuffer.wrap(iblock);
            int entries = blockSize / 4;
            for (int e = 0; e < entries; e++) {
                int ptr = bb.getInt();
                if (ptr >= 0) {
                    freeBlock(ptr);
                }
            }
            // liberar el bloque de índices también
            freeBlock(inode.indirect);
            inode.indirect = -1;
        }
        inode.size = 0;
    }

    // leer datos del inode (retorna exactamente inode.size bytes)
    public byte[] readDataFromInode(int ino) throws Exception {
        if (ino < 0 || ino >= inodes.length) throw new IllegalArgumentException("inode inválido");
        Inode inode = inodes[ino];
        if (inode == null) throw new Exception("inode no existe");
        int size = inode.size;
        byte[] result = new byte[size];
        int blockSize = sb.blockSize;
        int offset = 0;

        // directos primero
        for (int k = 0; k < inode.direct.length; k++) {
            if (inode.direct[k] < 0) break;
            int b = inode.direct[k];
            byte[] block = disk.readBlock(b); // b ya es absoluto
            int toCopy = Math.min(blockSize, size - offset);
            System.arraycopy(block, 0, result, offset, toCopy);
            offset += toCopy;
            if (offset >= size) return result;
        }

        // indirecto
        if (inode.indirect >= 0) {
            byte[] iblock = disk.readBlock(inode.indirect);
            ByteBuffer bb = ByteBuffer.wrap(iblock);
            int entries = blockSize / 4;
            for (int e = 0; e < entries; e++) {
                int ptr = bb.getInt();
                if (ptr < 0) break;
                byte[] block = disk.readBlock(ptr);
                int toCopy = Math.min(blockSize, size - offset);
                System.arraycopy(block, 0, result, offset, toCopy);
                offset += toCopy;
                if (offset >= size) return result;
            }
        }
        return result;
    }
    
    public int getInodeNumberFromPath(String path) throws Exception {
        if (path == null || path.isEmpty())
            throw new Exception("Path vacío");

        if (!path.startsWith("/"))
            throw new Exception("Solo se soportan rutas absolutas por ahora.");

        // case especial: root
        if (path.equals("/")) return 0;

        // dividir la ruta
        String[] parts = path.split("/");
        int currentInode = 0; // root

        // recorrer componentes de la ruta
        for (int i = 1; i < parts.length; i++) {
            String name = parts[i].trim();
            if (name.isEmpty()) continue;

            Inode curr = inodes[currentInode];
            if (curr == null || !curr.isDirectory)
                throw new Exception("El path atraviesa un nodo no directorio");

            // leer carpetas dentro del current
            List<DirectoryEntry> entries = readDirectory(currentInode);

            boolean found = false;
            for (DirectoryEntry e : entries) {
                if (e.name.equals(name)) {
                    currentInode = e.inode;
                    found = true;
                    break;
                }
            }

            if (!found)
                throw new Exception("No existe '"+ name +"' en el path: " + path);
        }

        return currentInode;
    }
    
    private boolean checkPermission(Inode inode, int requiredPerm, int currentUser, int currentGroup) {
        int perm = inode.permissions;
        int ownerPerm = (perm / 100) % 10;
        int groupPerm = (perm / 10) % 10;
        int otherPerm = perm % 10;

        int permBits;
        if (currentUser == inode.owner) permBits = ownerPerm;
        else if (currentGroup == inode.group) permBits = groupPerm;
        else permBits = otherPerm;

        // requiredPerm: 4=read, 2=write, 1=execute
        return (permBits & requiredPerm) == requiredPerm;
    }
    
    private boolean canAccessDir(Inode inode, int currentUser, int currentGroup, boolean forListing) {
        int req = 1; // execute siempre necesario
        if (forListing) req |= 4; // read si es para listar
        else req |= 2;             // write si es para modificar (crear/borrar)
        return checkPermission(inode, req, currentUser, currentGroup);
    }
    
    public String findPathByName(String targetName) throws Exception {
        return recursiveFind("/", getInodeNumberFromPath("/"), targetName);
    }

    private String recursiveFind(String currentPath, int currentInode, String targetName) throws Exception {
        List<DirectoryEntry> entries = readDirectory(currentInode);

        for (DirectoryEntry e : entries) {
            if (e.name.equals(".") || e.name.equals("..")) continue;

            String fullPath = currentPath.equals("/") ? "/" + e.name : currentPath + "/" + e.name;

            // 🎯 Encontrado
            if (e.name.equals(targetName)) {
                return fullPath;
            }

            // Si es directorio, buscar dentro
            Inode child = inodes[e.inode];
            if (child.isDirectory) {
                String found = recursiveFind(fullPath, e.inode, targetName);
                if (found != null) return found;
            }
        }
        return null;
    }
    
    public void openFile(String path, int user, int group) throws Exception {
        int ino = getInodeNumberFromPath(path);
        Inode inode = inodes[ino];

        if (!checkPermission(inode, 4, user, group)) // 4 = read
            throw new Exception("No tiene permiso para leer este archivo");

        if (inode.isDirectory)
            throw new Exception("No se puede abrir un directorio");

        // Obtener contenido
        byte[] data = readFile(path);

        // Crear archivo temporal
        File temp = File.createTempFile("fs_edit_", ".txt");
        temp.deleteOnExit();

        // Guardarlo en disco
        try (FileOutputStream out = new FileOutputStream(temp)) {
            out.write(data);
        }

        // Abrir con editor del SO
        Desktop.getDesktop().open(temp);

        // Registrar
        openedExternalFiles.put(path,
            new TempOpenFile(ino, temp)
        );

        System.out.println("Archivo abierto externamente: " + temp.getAbsolutePath());
    }
    
    public void closeFile(String path, int user, int group) throws Exception {
        TempOpenFile f = openedExternalFiles.get(path);
        if (f == null || !f.isOpen)
            throw new Exception("El archivo no está abierto");

        // Leer el archivo temporal (modificado por el usuario)
        byte[] newData = Files.readAllBytes(f.tempFile.toPath());

        // Guardarlo en el FS
        writeFile(path, newData, user, group);

        // Cerrar
        f.isOpen = false;
        openedExternalFiles.remove(path);

        System.out.println("Archivo cerrado y cambios guardados.");
    }
    
    public void viewFCB(String path) throws Exception {
        int ino = getInodeNumberFromPath(path);
        Inode inode = inodes[ino];

        System.out.println("=== FCB de " + path + " ===");
        System.out.println("Nombre: " + path);
        System.out.println("Inode: " + ino);
        System.out.println("Dueño: " + inode.owner);
        System.out.println("Grupo: " + inode.group);
        System.out.println("Tamaño: " + inode.size + " bytes");
        //System.out.println("Direct blocks: " + Arrays.toString(inode.directBlocks));
       // System.out.println("Indirect block: " + inode.indirectBlock);
        System.out.println("Permisos: " + inode.permissions);
        System.out.println("¿Abierto?: " + openedExternalFiles.containsKey(path));
    }
    
    /*
    public void infoFS() {
        int used = bitmap.countUsedBlocks();
        int total = bitmap.totalBlocks();

        System.out.println("Nombre del FileSystem: " + this.fsName);
        System.out.println("Tamaño total: " + (total * blockSize) + " bytes");
        System.out.println("Espacio utilizado: " + (used * blockSize) + " bytes");
        System.out.println("Disponible: " + ((total - used) * blockSize) + " bytes");
    }
*/







}

