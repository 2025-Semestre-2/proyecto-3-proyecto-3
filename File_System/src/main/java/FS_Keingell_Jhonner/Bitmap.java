/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package FS_Keingell_Jhonner;


/**
 *
 * @author Keingell
 */


public class Bitmap {
    private final byte[] raw;   // raw bytes (length = (totalBlocks+7)/8)
    private final int totalBlocks;

    public Bitmap(int totalBlocks) {
        this.totalBlocks = totalBlocks;
        this.raw = new byte[(totalBlocks + 7) / 8];
    }

    // constructor desde bytes leídos del disco
    public Bitmap(byte[] raw, int totalBlocks) {
        if (raw.length != (totalBlocks + 7) / 8) {
            // raw puede ser mayor si vino en bloques completos; copia lo necesario
            byte[] copy = new byte[(totalBlocks + 7) / 8];
            System.arraycopy(raw, 0, copy, 0, copy.length);
            this.raw = copy;
        } else {
            this.raw = raw;
        }
        this.totalBlocks = totalBlocks;
    }

    public byte[] getRaw() {
        return raw;
    }

    public boolean isUsed(int blockIndex) {
        if (blockIndex < 0 || blockIndex >= totalBlocks) return true;
        int byteIdx = blockIndex / 8;
        int bit = blockIndex % 8;
        return ((raw[byteIdx] >> bit) & 1) == 1;
    }

    public void setUsed(int blockIndex) {
        if (blockIndex < 0 || blockIndex >= totalBlocks) return;
        int byteIdx = blockIndex / 8;
        int bit = blockIndex % 8;
        raw[byteIdx] = (byte) (raw[byteIdx] | (1 << bit));
    }

    public void setFree(int blockIndex) {
        if (blockIndex < 0 || blockIndex >= totalBlocks) return;
        int byteIdx = blockIndex / 8;
        int bit = blockIndex % 8;
        raw[byteIdx] = (byte) (raw[byteIdx] & ~(1 << bit));
    }

    // retorna el primer bloque libre o -1
    public int findFree() {
        for (int i = 0; i < totalBlocks; i++) {
            if (!isUsed(i)) return i;
        }
        return -1;
    }

    // busca n bloques contiguos y devuelve el índice inicial o -1
    public int findFreeContiguous(int n) {
        if (n <= 0) return -1;
        int consec = 0;
        int start = -1;
        for (int i = 0; i < totalBlocks; i++) {
            if (!isUsed(i)) {
                if (consec == 0) start = i;
                consec++;
                if (consec == n) return start;
            } else {
                consec = 0;
                start = -1;
            }
        }
        return -1;
    }
}

