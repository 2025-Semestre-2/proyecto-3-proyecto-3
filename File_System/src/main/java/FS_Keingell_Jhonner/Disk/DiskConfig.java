/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package FS_Keingell_Jhonner.Disk;

/**
 *
 * @author Keingell
 */

import com.google.gson.Gson;
import java.io.FileReader;

public class DiskConfig {
    public String diskFile;
    public int diskSizeMB;
    public int blockSize;
    public int inodeSize;
    public int inodesReserved;

    public static DiskConfig loadFromFile(String path) throws Exception {
        Gson gson = new Gson();
        try (FileReader fr = new FileReader(path)) {
            return gson.fromJson(fr, DiskConfig.class);
        }
    }
}
