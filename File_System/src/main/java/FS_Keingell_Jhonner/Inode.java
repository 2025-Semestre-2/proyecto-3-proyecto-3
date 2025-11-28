/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package FS_Keingell_Jhonner;

import java.nio.ByteBuffer;
import java.util.Arrays;

/**
 *
 * @author Keingell
 */

public class Inode {

    public boolean isDirectory;
    public int owner;
    public int group;
    public int permissions;
    public int size;
    public int[] direct = new int[8]; // 8 punteros directos
    public int indirect; // puntero a bloque de índices (-1 si none)
    public long ctime;
    public long mtime;

    public Inode() {
        Arrays.fill(direct, -1);
        indirect = -1;
        size = 0;
        owner = 0;
        group = 0;
        permissions = 0;
        isDirectory = false;
        ctime = System.currentTimeMillis();
        mtime = ctime;
    }

    // Serializa inode a 128 bytes
    public byte[] toBytes() {
        ByteBuffer bb = ByteBuffer.allocate(128);
        bb.put((byte) (isDirectory ? 1 : 0));
        bb.putInt(owner);
        bb.putInt(group);
        bb.putInt(permissions);
        bb.putInt(size);
        for (int i = 0; i < direct.length; i++) bb.putInt(direct[i]);
        bb.putInt(indirect);
        bb.putLong(ctime);
        bb.putLong(mtime);
        // relleno hasta 128 bytes (ByteBuffer ya lo inicializa a 0)
        return bb.array();
    }

    // Deserializa 128 bytes a Inode
    public static Inode fromBytes(byte[] data) {
        if (data == null || data.length < 128) {
            throw new IllegalArgumentException("Need 128 bytes for inode");
        }

        // DETECCIÓN DE INODE VACÍO (todo ceros)
        boolean allZero = true;
        for (byte b : data) {
            if (b != 0) {
                allZero = false;
                break;
            }
        }
        if (allZero) return null;  // inode libre

        // --- Si no está vacío, deserializamos normalmente ---
        ByteBuffer bb = ByteBuffer.wrap(data);
        Inode inode = new Inode();

        inode.isDirectory = (bb.get() != 0);
        inode.owner = bb.getInt();
        inode.group = bb.getInt();
        inode.permissions = bb.getInt();
        inode.size = bb.getInt();

        for (int i = 0; i < inode.direct.length; i++) {
            inode.direct[i] = bb.getInt();
        }

        inode.indirect = bb.getInt();
        inode.ctime = bb.getLong();
        inode.mtime = bb.getLong();

        return inode;
    }

}