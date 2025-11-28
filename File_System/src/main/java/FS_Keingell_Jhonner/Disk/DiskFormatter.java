/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package FS_Keingell_Jhonner.Disk;

/**
 *
 * @author Keingell
 */

import FS_Keingell_Jhonner.Bitmap;
import FS_Keingell_Jhonner.DirectoryEntry;
import FS_Keingell_Jhonner.Disk.DiskDriver;
import FS_Keingell_Jhonner.Disk.DiskConfig;
import FS_Keingell_Jhonner.File_System;
import FS_Keingell_Jhonner.Inode;
import FS_Keingell_Jhonner.Superblock;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class DiskFormatter {

    private final DiskConfig cfg;

    public DiskFormatter(DiskConfig cfg) {
        this.cfg = cfg;
    }

    public void format() throws Exception {
        String filename = cfg.diskFile;
        int blockSize = cfg.blockSize;
        long diskBytes = ((long) cfg.diskSizeMB) * 1024L * 1024L;
        long totalBlocksLong = diskBytes / blockSize;
        if (totalBlocksLong <= 10) throw new Exception("disco demasiado pequeño");
        int totalBlocks = (int) totalBlocksLong;

        // calculamos bitmap: cantidad de bytes necesarios (bits = totalBlocks)
        int bitmapBytes = (totalBlocks + 7) / 8;
        int bitmapBlocks = (bitmapBytes + blockSize - 1) / blockSize;

        // calculamos inodes reservados y bloques de inodes
        int inodesReserved = Math.max(1, cfg.inodesReserved);
        int inodeSize = Math.max(64, cfg.inodeSize); // por seguridad
        long inodeTableBytes = (long) inodesReserved * inodeSize;
        int inodeBlocks = (int) ((inodeTableBytes + blockSize - 1) / blockSize);

        // definir offsets
        int superblockBlock = 0;
        int bitmapStart = superblockBlock + 1;
        int inodeStart = bitmapStart + bitmapBlocks;
        int dataStart = inodeStart + inodeBlocks;

        if (dataStart >= totalBlocks) throw new Exception("disco muy pequeño para estructuras reservadas");

        // crea archivo y setea tamaño total
        DiskDriver dd = new DiskDriver(filename, blockSize, true);
        dd.setLength(diskBytes);

        // Superblock
        Superblock sb = new Superblock();
        sb.totalBlocks = totalBlocks;
        sb.blockSize = blockSize;
        sb.bitmapStart = bitmapStart;
        sb.bitmapBlocks = bitmapBlocks;
        sb.inodeStart = inodeStart;
        sb.inodeBlocks = inodeBlocks;
        sb.dataStart = dataStart;
        sb.inodesReserved = inodesReserved;

        // escribir superblock en bloque 0
        dd.writeBlock(superblockBlock, sb.toBytes(blockSize));

        // bloque cero para limpieza
        byte[] zeroBlock = new byte[blockSize];
        Arrays.fill(zeroBlock, (byte)0);

        // limpiar bloques del bitmap e inodes
        for (int i = 0; i < bitmapBlocks; i++) dd.writeBlock(bitmapStart + i, zeroBlock);
        for (int i = 0; i < inodeBlocks; i++)  dd.writeBlock(inodeStart + i, zeroBlock);

        // crear instancia temporal del FS (necesitamos métodos de FS)
        File_System fs = new File_System();
        fs.disk = dd;
        fs.sb = sb;

        // Inicializar la estructura Bitmap EN MEMORIA usando la clase Bitmap
        // la clase Bitmap espera raw o totalBlocks; aquí creamos uno nuevo vacío
        fs.bitmap = new Bitmap(sb.totalBlocks);

        // marcar como usados todos los bloques de las estructuras reservadas:
        // superblock (0), bitmap (bitmapStart .. bitmapStart+bitmapBlocks-1),
        // inode table (inodeStart .. inodeStart+inodeBlocks-1)
        fs.bitmap.setUsed(0); // superblock
        for (int b = sb.bitmapStart; b < sb.bitmapStart + sb.bitmapBlocks; b++) {
            fs.bitmap.setUsed(b);
        }
        for (int b = sb.inodeStart; b < sb.inodeStart + sb.inodeBlocks; b++) {
            fs.bitmap.setUsed(b);
        }

        // Persistir el bitmap inmediatamente en disco
        fs.saveBitmap(dd, sb, fs.bitmap);

        // Inicializar tabla de inodes en memoria y crear inode 0 (root)
        fs.inodes = new Inode[sb.inodesReserved];
        Inode rootInode = new Inode();
        rootInode.isDirectory = true;
        fs.inodes[0] = rootInode;
        fs.saveInodes(); // escribe la tabla de inodes al área de inodes

        // crear directorio raíz con '.' y '..' y escribirlo en data area
        List<DirectoryEntry> entries = new ArrayList<>();
        entries.add(new DirectoryEntry(".", 0));
        entries.add(new DirectoryEntry("..", 0));
        fs.writeDirectory(0, entries); // este método debe asignar bloques y actualizar inode[0]

        // opcional: escribir un bloque cero en dataStart para forzar existencia
        dd.writeBlock(dataStart, zeroBlock);

        // cerrar disco
        dd.close();

        // Mensaje final
        System.out.println("Formato completado:");
        System.out.println(" disco = " + filename);
        System.out.println(" totalBlocks = " + totalBlocks);
        System.out.println(" blockSize = " + blockSize);
        System.out.println(" bitmap: start=" + bitmapStart + " blocks=" + bitmapBlocks);
        System.out.println(" inode table: start=" + inodeStart + " blocks=" + inodeBlocks + " (inodes reserved=" + inodesReserved + ")");
        System.out.println(" dataStart = " + dataStart);
    }

    // Helper para producir bloque de ceros
    private byte[] zeroBlock(int blockSize) {
        return new byte[blockSize];
    }

    // utilidad para leer el superblock desde disco en caso de mount (si la necesitás)
    public static Superblock readSuperblock(DiskDriver dd) throws Exception {
        byte[] b = dd.readBlock(0);
        return Superblock.fromBytes(b);
    }
}