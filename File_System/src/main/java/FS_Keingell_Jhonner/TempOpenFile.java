/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package FS_Keingell_Jhonner;

import java.io.File;

/**
 *
 * @author Keingell
 */
public class TempOpenFile {
    public int inode;
    public File tempFile;
    public boolean isOpen;

    public TempOpenFile(int inode, File tempFile) {
        this.inode = inode;
        this.tempFile = tempFile;
        this.isOpen = true;
    }
}
