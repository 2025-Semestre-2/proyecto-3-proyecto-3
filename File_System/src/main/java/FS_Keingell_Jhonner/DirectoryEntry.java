/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package FS_Keingell_Jhonner;

import java.nio.ByteBuffer;

/**
 *
 * @author Keingell
 */
public class DirectoryEntry {

    public String name;
    public int inode;

    public DirectoryEntry(String name, int inode) {
        this.name = name;
        this.inode = inode;
    }

    // Serializa una entrada
    public byte[] toBytes() throws Exception {
        byte[] nameBytes = name.getBytes("UTF-8");
        ByteBuffer bb = ByteBuffer.allocate(2 + nameBytes.length + 4);

        bb.putShort((short) nameBytes.length);
        bb.put(nameBytes);
        bb.putInt(inode);

        return bb.array();
    }

    // Deserializa desde un offset de un buffer
    public static DirectoryEntry fromBytes(byte[] buffer, int offset) throws Exception {
        ByteBuffer bb = ByteBuffer.wrap(buffer);

        bb.position(offset);
        int nameLen = bb.getShort() & 0xFFFF;

        byte[] nameBytes = new byte[nameLen];
        bb.get(nameBytes);

        int inode = bb.getInt();
        return new DirectoryEntry(new String(nameBytes, "UTF-8"), inode);
    }
}
