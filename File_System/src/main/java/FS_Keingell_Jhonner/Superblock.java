/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package FS_Keingell_Jhonner;

/**
 *
 * @author Keingell
 */

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.nio.ByteBuffer;

public class Superblock {
    public int totalBlocks;
    public int blockSize;
    public int bitmapStart;    // bloque donde inicia bitmap
    public int bitmapBlocks;   // cuántos bloques ocupa el bitmap
    public int inodeStart;     // bloque donde inicia tabla de inodes
    public int inodeBlocks;    // bloques reservados a inodes
    public int dataStart;      // primer bloque de datos (archivos/directorios)
    public int inodesReserved; // cantidad total de inodes reservados
    public int magic = 0x4D495346; // 'MISF' por ejemplo

    public byte[] toBytes(int blockSize) throws Exception {
        // Serializamos campos básicos en orden fijo dentro de blockSize
        ByteArrayOutputStream baos = new ByteArrayOutputStream(blockSize);
        DataOutputStream dos = new DataOutputStream(baos);

        dos.writeInt(magic);
        dos.writeInt(totalBlocks);
        dos.writeInt(blockSize);
        dos.writeInt(bitmapStart);
        dos.writeInt(bitmapBlocks);
        dos.writeInt(inodeStart);
        dos.writeInt(inodeBlocks);
        dos.writeInt(dataStart);
        dos.writeInt(inodesReserved);

        // Rellenar hasta blockSize con ceros
        int written = baos.size();
        byte[] padding = new byte[Math.max(0, blockSize - written)];
        dos.write(padding);

        dos.flush();
        byte[] b = baos.toByteArray();
        dos.close();
        return b;
    }

    public static Superblock fromBytes(byte[] data) throws Exception {
        ByteBuffer bb = ByteBuffer.wrap(data);
        Superblock s = new Superblock();
        s.magic = bb.getInt();
        s.totalBlocks = bb.getInt();
        s.blockSize = bb.getInt();
        s.bitmapStart = bb.getInt();
        s.bitmapBlocks = bb.getInt();
        s.inodeStart = bb.getInt();
        s.inodeBlocks = bb.getInt();
        s.dataStart = bb.getInt();
        s.inodesReserved = bb.getInt();
        return s;
    }
}
