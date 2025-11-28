/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package FS_Keingell_Jhonner.Disk;

/**
 *
 * @author Keingell
 */

import java.io.RandomAccessFile;

public class DiskDriver {
    private RandomAccessFile disk;
    private final int blockSize;

    public DiskDriver(String filename, int blockSize, boolean createIfMissing) throws Exception {
        this.blockSize = blockSize;
        if (createIfMissing) {
            // crea el archivo si no existe
            disk = new RandomAccessFile(filename, "rw");
        } else {
            disk = new RandomAccessFile(filename, "rw");
            if (disk.length() == 0) {
                throw new Exception("Archivo de disco vacío");
            }
        }
    }

    public void writeBlock(int blockNumber, byte[] data) throws Exception {
        if (data.length != blockSize) {
            throw new IllegalArgumentException("data.length debe ser exactamente blockSize");
        }
        disk.seek(((long) blockNumber) * blockSize);
        disk.write(data);
    }

    public byte[] readBlock(int blockNumber) throws Exception {
        byte[] buffer = new byte[blockSize];
        long pos = ((long) blockNumber) * blockSize;
        if (pos >= disk.length()) {
            throw new IllegalArgumentException("Bloque fuera de rango");
        }
        disk.seek(pos);
        int read = disk.read(buffer);
        if (read < blockSize) {
            // completar con ceros si es necesario
            for (int i = read; i < blockSize; i++) buffer[i] = 0;
        }
        return buffer;
    }

    public void setLength(long bytes) throws Exception {
        disk.setLength(bytes);
    }

    public long length() throws Exception {
        return disk.length();
    }

    public void close() throws Exception {
        disk.close();
    }
}
