/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package FS_Keingell_Jhonner;

import FS_Keingell_Jhonner.Disk.DiskDriver;

/**
 *
 * @author Keingell
 */
public class BitmapIO {

    // Carga bitmap desde disco usando dd y sb
    public static Bitmap loadBitmap(DiskDriver dd, Superblock sb) throws Exception {
        int totalBytes = (sb.totalBlocks + 7) / 8;
        byte[] bitmapData = new byte[totalBytes];

        int offset = 0;
        for (int i = 0; i < sb.bitmapBlocks; i++) {
            byte[] block = dd.readBlock(sb.bitmapStart + i);
            int toCopy = Math.min(sb.blockSize, totalBytes - offset);
            System.arraycopy(block, 0, bitmapData, offset, toCopy);
            offset += toCopy;
            if (offset >= totalBytes) break;
        }
        return new Bitmap(bitmapData, sb.totalBlocks);
    }

    // Guarda bitmap en disco (sobrescribe bloques del bitmap)
    public static void saveBitmap(DiskDriver dd, Superblock sb, Bitmap bitmap) throws Exception {
        byte[] raw = bitmap.getRaw();
        int offset = 0;
        for (int i = 0; i < sb.bitmapBlocks; i++) {
            byte[] block = new byte[sb.blockSize]; // por defecto ceros
            int toCopy = Math.min(sb.blockSize, raw.length - offset);
            if (toCopy > 0) System.arraycopy(raw, offset, block, 0, toCopy);
            dd.writeBlock(sb.bitmapStart + i, block);
            offset += toCopy;
            if (offset >= raw.length) break;
        }
    }
}
