/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package FS_Keingell_Jhonner;
import FS_Keingell_Jhonner.Disk.DiskConfig;
import FS_Keingell_Jhonner.Disk.DiskFormatter;
import java.util.List;


public class Main {

    public static void main(String[] args) {
        try {
            System.out.println("\n=== INICIO DE PRUEBAS FS COMPLETO ===");

            // ---------------------------------------------------------
            // 1. Cargar config.json y formatear disco
            // ---------------------------------------------------------
            String cfgPath = "C:/Users/Keingell/OneDrive - Estudiantes ITCR/Documentos/NetBeansProjects/File_System/src/main/resources/config.json";
            DiskConfig cfg = DiskConfig.loadFromFile(cfgPath);

            System.out.println("\n=== FORMATEANDO DISCO ===");
            DiskFormatter fmt = new DiskFormatter(cfg);
            fmt.format();

            // ---------------------------------------------------------
            // 2. Montar FS
            // ---------------------------------------------------------
            System.out.println("\n=== MONTANDO FS ===");
            File_System fs = new File_System();
            fs.mount(cfg.diskFile);

            System.out.println("FS montado correctamente.");
            System.out.println("Total inodes: " + fs.inodes.length);
            System.out.println("Bitmap bytes: " + fs.bitmap.getRaw().length);

            // ---------------------------------------------------------
            // 3. Crear directorios y subdirectorios
            // ---------------------------------------------------------
            System.out.println("\n=== CREANDO DIRECTORIOS ===");
            fs.createDirectory("/docs", 0, 0, 755);
            fs.createDirectory("/docs/personal", 0, 0, 755);
            fs.createDirectory("/docs/work", 0, 0, 755);

            System.out.println("Contenido de /docs:");
            printDir(fs.listDirectory("/docs"));

            // ---------------------------------------------------------
            // 4. Crear archivos y escribir contenido
            // ---------------------------------------------------------
            System.out.println("\n=== CREANDO Y ESCRIBIENDO ARCHIVOS ===");
            fs.createFile("/docs/personal/diario.txt", 42, 7, 600);
            Inode inode = fs.getInode("/docs/personal/diario.txt");
            fs.writeFile("/docs/personal/diario.txt", "Hola mundo FS!".getBytes(),inode.owner,inode.group);

            byte[] readData = fs.readFile("/docs/personal/diario.txt");
            System.out.println("Contenido leído: " + new String(readData));

            // ---------------------------------------------------------
            // 5. Probar permisos y propietarios
            // ---------------------------------------------------------
            System.out.println("\n=== TEST PERMISOS Y PROPIETARIOS ===");
            fs.chmod("/docs/personal/diario.txt", 644);
            fs.chown("/docs/personal/diario.txt", "48");
            fs.chgrp("/docs/personal/diario.txt", "6");

            inode = fs.getInode("/docs/personal/diario.txt");
            System.out.println("Permisos: " + inode.permissions + ", owner: " + inode.owner + ", group: " + inode.group);

            // ---------------------------------------------------------
            // 6. Abrir, leer, escribir y cerrar archivos
            // ---------------------------------------------------------
            System.out.println("\n=== TEST OPEN / WRITE / READ / CLOSE ===");
            int fd = fs.open("/docs/personal/diario.txt",inode.owner,inode.group);
            System.out.println("Archivo abierto con fd=" + fd);

            fs.writeFile("/docs/personal/diario.txt", "Actualizando FS!".getBytes(),inode.owner,inode.group);
            fs.close("/docs/personal/diario.txt");
            byte[] newData = fs.readFile("/docs/personal/diario.txt");
            fs.openFile("/docs/personal/diario.txt", inode.owner, inode.group);
            sleepSeconds(20);
            fs.closeFile("/docs/personal/diario.txt", inode.owner, inode.group);
            fs.openFile("/docs/personal/diario.txt", inode.owner, inode.group);
            System.out.println("Contenido leído después de escribir: " + new String(newData));

            fs.close("/docs/personal/diario.txt");
            System.out.println("Archivo cerrado.");

            // ---------------------------------------------------------
            // 7. Listar directorios y movernos entre carpetas
            // ---------------------------------------------------------
            System.out.println("\n=== LISTAR Y NAVEGAR DIRECTORIOS ===");
            fs.createDirectory("/docs/work/proyectos", 0, 0, 755);
            fs.createFile("/docs/work/proyectos/proyecto1.txt", 1, 1, 644);
            fs.createFile("/docs/work/proyectos/proyecto2.txt", 1, 1, 644);

            System.out.println("Contenido de /docs/work/proyectos:");
            String p = fs.findPathByName("proyecto1.txt");
            System.out.println("Encontrado en: " + p);

            printDir(fs.listDirectory("/docs/work/proyectos"));

            // ---------------------------------------------------------
            // 8. Probar borrado recursivo
            // ---------------------------------------------------------
            System.out.println("\n=== TEST DELETE DIRECTORY RECURSIVO ===");
            inode = fs.getInode("/docs");
            fs.deleteDirectory("/docs", true,inode.owner,inode.group);

            System.out.println("Contenido de / después de borrar /docs:");
            printDir(fs.listDirectory("/"));

            // ---------------------------------------------------------
            // 9. Validar inodes y bitmap
            // ---------------------------------------------------------
            System.out.println("\n=== VALIDACIÓN INODES Y BITMAP ===");
            int testInode = fs.allocateInode(false, 10, 20, 755);
            System.out.println("Nuevo inode asignado = " + testInode);

            fs.freeInode(testInode);
            System.out.println("Inode " + testInode + " liberado.");

            System.out.println("\n=== PRUEBAS COMPLETAS EXITOSAMENTE ===");

        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private static void printDir(List<DirectoryEntry> entries) {
        for (DirectoryEntry e : entries) {
            System.out.println("  " + e.name + " → inode " + e.inode);
        }
    }
    
    public static void sleepSeconds(int seconds) {
        try {
            Thread.sleep(seconds * 1000L);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}






