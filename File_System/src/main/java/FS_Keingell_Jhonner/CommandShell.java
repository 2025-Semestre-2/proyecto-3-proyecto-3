/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package FS_Keingell_Jhonner;

/**
 *
 * @author jhonn
 */

import FS_Keingell_Jhonner.Disk.DiskConfig;
import FS_Keingell_Jhonner.Disk.DiskFormatter;
import java.io.BufferedReader;
import java.io.Console;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;

public class CommandShell {

    private File_System fs = null;
    private String currentDir = "/";
    private int currentUser = 0;
    private int currentGroup = 0;

    // usuarios/grupos en memoria (nombre -> uid/gid)
    private final Map<String, Integer> userMap = new HashMap<>();
    private final Map<Integer, String> uidToUser = new HashMap<>();
    private final Map<String, Integer> groupMap = new HashMap<>();
    private final Map<Integer, String> gidToGroup = new HashMap<>();

    private final Map<String, String> passwordMap = new HashMap<>();

    private final BufferedReader stdin = new BufferedReader(new InputStreamReader(System.in));
    private final Console console = System.console();

    public CommandShell() {
        // inicializar usuario root en memoria (si aún no hay FS montado)
        userMap.put("root", 0);
        uidToUser.put(0, "root");
        groupMap.put("root", 0);
        gidToGroup.put(0, "root");
        passwordMap.put("root", "root"); // contraseña por defecto 'root' — se pedirá cambiar tras format
    }

    public void runInteractive() {
        System.out.println("FS Shell (comandos: format, exit, useradd, groupadd, passwd, su). Escribe 'help' para ayuda.");
        while (true) {
            try {
                System.out.print(prompt());
                String line = stdin.readLine();
                if (line == null) break;
                line = line.trim();
                if (line.isEmpty()) continue;
                if (line.equals("help")) { printHelp(); continue; }
                executeLine(line);
            } catch (Exception e) {
                System.out.println("Error: " + e.getMessage());
                e.printStackTrace(System.out);
            }
        }
    }

    private String prompt() {
        String user = uidToUser.getOrDefault(currentUser, String.valueOf(currentUser));
        return user + ":" + currentDir + "$ ";
    }

    private void printHelp() {
        System.out.println("Comandos disponibles:");
        System.out.println(" format                - crea/format disco virtual (miDiscoDuro.fs) y crea root");
        System.out.println(" exit                  - salir del shell");
        System.out.println(" useradd <username>    - crea usuario (root required)");
        System.out.println(" groupadd <groupname>  - crea grupo (root required)");
        System.out.println(" passwd <username>     - cambiar contraseña (root o el propio usuario)");
        System.out.println(" su [username]         - cambiar usuario (sin args -> root)");
        System.out.println(" help                  - esta ayuda");
    }

    // -----------------------
    // Ejecutar línea
    // -----------------------
    public void executeLine(String line) throws Exception {
        String[] toks = tokenize(line);
        if (toks.length == 0) return;
        String cmd = toks[0];
        String[] args = Arrays.copyOfRange(toks, 1, toks.length);

        switch (cmd) {
            case "format":
                cmdFormat(args);
                break;
            case "exit":
                cmdExit(args);
                break;
            case "useradd":
                cmdUseradd(args);
                break;
            case "groupadd":
                cmdGroupadd(args);
                break;
            case "passwd":
                cmdPasswd(args);
                break;
            case "su":
                cmdSu(args);
                break;
            default:
                System.out.println("Comando no soportado por este shell mínimo: " + cmd);
        }
    }

    private String[] tokenize(String line) {
        return line.trim().split("\\s+");
    }

    // -----------------------
    // COMMANDS
    // -----------------------

    /**
     * format
     * - solicita tamaño en MB (entero)
     * - crea archivo miDiscoDuro.fs
     * - crea estructura usando DiskFormatter con parámetros por defecto
     * - monta FS, crea /home/root y /etc, y crea usuario root pidiéndole contraseña
     */
    private void cmdFormat(String[] args) {
        try {
            System.out.println("Iniciando formateo del disco virtual.");
            int sizeMB = -1;
            while (sizeMB <= 0) {
                System.out.print("Tamaño en MB (entero, p.ej. 10): ");
                String s = stdin.readLine();
                if (s == null) return;
                s = s.trim();
                try {
                    sizeMB = Integer.parseInt(s);
                    if (sizeMB <= 0) {
                        System.out.println("Debe ser entero positivo.");
                    }
                } catch (NumberFormatException ex) {
                    System.out.println("Entrada inválida. Ingresa un número entero.");
                }
            }

            DiskConfig cfg = new DiskConfig();
            cfg.diskFile = "miDiscoDuro.fs";
            cfg.diskSizeMB = sizeMB;
            cfg.blockSize = 1024;
            cfg.inodeSize = 128;
            cfg.inodesReserved = 1024;

            DiskFormatter fmt = new DiskFormatter(cfg);
            fmt.format();

            // Montar FS automáticamente
            File_System newFs = new File_System();
            newFs.mount(cfg.diskFile);
            this.fs = newFs;
            this.currentDir = "/";

            // Crear /etc y /home y crear root home
            try {
                fs.createDirectory("/etc", 0, 0, 755);
            } catch (Exception ignore) {}
            try {
                fs.createDirectory("/home", 0, 0, 755);
            } catch (Exception ignore) {}
            try {
                fs.createDirectory("/home/root", 0, 0, 700);
            } catch (Exception ignore) {}

            // Pedir contraseña para root
            String rootPass = askPasswordTwice("Define contraseña para root: ");
            if (rootPass == null) {
                // si hubo error, usar 'root' por defecto
                rootPass = "root";
                System.out.println("Usando contraseña por defecto 'root'");
            }
            // almacenar en memoria y persistir en /etc
            userMap.clear();
            uidToUser.clear();
            groupMap.clear();
            gidToGroup.clear();
            passwordMap.clear();

            userMap.put("root", 0);
            uidToUser.put(0, "root");
            groupMap.put("root", 0);
            gidToGroup.put(0, "root");
            passwordMap.put("root", rootPass);

            persistUsersAndGroups();

            System.out.println("Formateo completado y usuario root creado. Home: /home/root");
            System.out.println("Disco: " + cfg.diskFile + " (" + cfg.diskSizeMB + " MB)");
        } catch (Exception e) {
            System.out.println("format error: " + e.getMessage());
            e.printStackTrace(System.out);
        }
    }

    private void cmdExit(String[] args) {
        System.out.println("Saliendo...");
        System.exit(0);
    }

    /**
     * useradd <username>
     * - solo root (uid 0) puede crear usuarios
     * - solicita nombre completo y contraseña (y confirmación)
     * - crea home en /home/<username>
     * - persiste info en /etc/passwd y /etc/shadow
     */
    private void cmdUseradd(String[] args) {
        try {
            if (args.length != 1) {
                System.out.println("Uso: useradd <username>");
                return;
            }
            if (currentUser != 0) {
                System.out.println("Solo root puede crear usuarios.");
                return;
            }
            String username = args[0].trim();
            if (username.isEmpty()) {
                System.out.println("Username vacío.");
                return;
            }
            if (userMap.containsKey(username)) {
                System.out.println("Usuario ya existe: " + username);
                return;
            }

            System.out.print("Nombre completo: ");
            String fullname = stdin.readLine();
            if (fullname == null) fullname = "";

            String pass = askPasswordTwice("Contraseña para " + username + ": ");
            if (pass == null) {
                System.out.println("Contraseña no definida. Abortando.");
                return;
            }

            int newUid = nextFreeUid();
            int newGid = newUid;
            userMap.put(username, newUid);
            uidToUser.put(newUid, username);
            groupMap.put(username, newGid);
            gidToGroup.put(newGid, username);
            passwordMap.put(username, pass);

            // crear home
            String homePath = "/home/" + username;
            try {
                fs.createDirectory(homePath, newUid, newGid, 700);
            } catch (Exception e) {
                try {
                    fs.createDirectory(homePath, 0, 0, 700);
                } catch (Exception ex) {
                    System.out.println("No se pudo crear home: " + ex.getMessage());
                }
            }

            persistUsersAndGroups();

            System.out.println("Usuario creado: " + username + " (uid=" + newUid + ", gid=" + newGid + "), home=" + homePath);
        } catch (Exception e) {
            System.out.println("useradd error: " + e.getMessage());
            e.printStackTrace(System.out);
        }
    }

    /**
     * groupadd <groupname>
     * - solo root puede crear grupos
     */
    private void cmdGroupadd(String[] args) {
        try {
            if (args.length != 1) {
                System.out.println("Uso: groupadd <groupname>");
                return;
            }
            if (currentUser != 0) {
                System.out.println("Solo root puede crear grupos.");
                return;
            }
            String gname = args[0].trim();
            if (gname.isEmpty()) {
                System.out.println("Nombre de grupo vacío.");
                return;
            }
            if (groupMap.containsKey(gname)) {
                System.out.println("Grupo ya existe: " + gname);
                return;
            }
            int newGid = nextFreeGid();
            groupMap.put(gname, newGid);
            gidToGroup.put(newGid, gname);

            persistUsersAndGroups();
            System.out.println("Grupo creado: " + gname + " (gid=" + newGid + ")");
        } catch (Exception e) {
            System.out.println("groupadd error: " + e.getMessage());
            e.printStackTrace(System.out);
        }
    }

    /**
     * passwd <username>
     * - solicita nueva contraseña y confirmación
     * - solo root o el propio usuario pueden cambiar la contraseña
     */
    private void cmdPasswd(String[] args) {
        try {
            if (args.length != 1) {
                System.out.println("Uso: passwd <username>");
                return;
            }
            String username = args[0].trim();
            if (!userMap.containsKey(username)) {
                System.out.println("Usuario no existe: " + username);
                return;
            }
            int uid = userMap.get(username);
            if (currentUser != 0 && currentUser != uid) {
                System.out.println("No tienes permiso para cambiar la contraseña de " + username);
                return;
            }

            String pass = askPasswordTwice("Nueva contraseña para " + username + ": ");
            if (pass == null) {
                System.out.println("No se cambió la contraseña.");
                return;
            }
            passwordMap.put(username, pass);
            persistUsersAndGroups();
            System.out.println("Contraseña actualizada para " + username);
        } catch (Exception e) {
            System.out.println("passwd error: " + e.getMessage());
            e.printStackTrace(System.out);
        }
    }

    /**
     * su [username]
     * - sin argumentos: cambia a root (uid 0)
     * - con username: solicita la contraseña del account y la valida
     */
    private void cmdSu(String[] args) {
        try {
            String target = "root";
            if (args.length >= 1) target = args[0].trim();

            if (!userMap.containsKey(target)) {
                System.out.println("Usuario no existe: " + target);
                return;
            }

            // solicitar contraseña
            String provided = askPassword("Contraseña para " + target + ": ");
            if (provided == null) {
                System.out.println("Operación cancelada.");
                return;
            }
            String actual = passwordMap.get(target);
            if (actual == null) actual = "";

            if (actual.equals(provided)) {
                int uid = userMap.get(target);
                int gid = groupMap.getOrDefault(target, uid);
                currentUser = uid;
                currentGroup = gid;
                System.out.println("Sesión cambiada a " + target + " (uid=" + uid + ")");
            } else {
                System.out.println("Contraseña incorrecta.");
            }
        } catch (Exception e) {
            System.out.println("su error: " + e.getMessage());
            e.printStackTrace(System.out);
        }
    }

    private int nextFreeUid() {
        int uid = 1;
        while (uidToUser.containsKey(uid)) uid++;
        return uid;
    }

    private int nextFreeGid() {
        int gid = 1;
        while (gidToGroup.containsKey(gid)) gid++;
        return gid;
    }

    private String askPassword(String prompt) {
        try {
            if (console != null) {
                char[] pw = console.readPassword(prompt);
                if (pw == null) return null;
                return new String(pw);
            } else {
                System.out.print(prompt);
                String s = stdin.readLine();
                return s;
            }
        } catch (Exception e) {
            return null;
        }
    }

    private String askPasswordTwice(String prompt) {
        try {
            String p1 = askPassword(prompt);
            if (p1 == null) return null;
            String p2 = askPassword("Confirmar contraseña: ");
            if (p2 == null) return null;
            if (!p1.equals(p2)) {
                System.out.println("Las contraseñas no coinciden.");
                return null;
            }
            return p1;
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Persiste usuarios/grupos en /etc/passwd, /etc/shadow, /etc/group (formatos simples).
     * Cada vez que se invoca, sobrescribe esos archivos con el contenido actual en memoria.
     */
    private void persistUsersAndGroups() {
        try {
            if (fs == null) {
                // no hay FS montado; nada que persistir
                return;
            }

            // asegurarnos de que /etc existe
            try { fs.createDirectory("/etc", 0, 0, 755); } catch (Exception ignore) {}

            // /etc/passwd : lines: username:uid:gid:fullname:home
            StringBuilder passwdSb = new StringBuilder();
            for (Map.Entry<String, Integer> e : userMap.entrySet()) {
                String uname = e.getKey();
                int uid = e.getValue();
                int gid = groupMap.getOrDefault(uname, uid);
                String fullname = ""; // no guardamos full name en este simple impl.
                String home = "/home/" + uname;
                passwdSb.append(uname).append(":").append(uid).append(":").append(gid)
                        .append(":").append(fullname).append(":").append(home).append("\n");
            }

            // /etc/shadow : username:password
            StringBuilder shadowSb = new StringBuilder();
            for (Map.Entry<String, String> e : passwordMap.entrySet()) {
                shadowSb.append(e.getKey()).append(":").append(e.getValue()).append("\n");
            }

            // /etc/group : groupname:gid
            StringBuilder groupSb = new StringBuilder();
            for (Map.Entry<String, Integer> e : groupMap.entrySet()) {
                groupSb.append(e.getKey()).append(":").append(e.getValue()).append("\n");
            }

            // crear/actualizar archivos en FS
            writeOrCreateFileInFs("/etc/passwd", passwdSb.toString().getBytes(StandardCharsets.UTF_8));
            writeOrCreateFileInFs("/etc/shadow", shadowSb.toString().getBytes(StandardCharsets.UTF_8));
            writeOrCreateFileInFs("/etc/group", groupSb.toString().getBytes(StandardCharsets.UTF_8));

        } catch (Exception ex) {
            System.out.println("persistUsersAndGroups error: " + ex.getMessage());
            ex.printStackTrace(System.out);
        }
    }

    private void writeOrCreateFileInFs(String path, byte[] data) throws Exception {
        try {
            // si existe, sobrescribir
            fs.getInode(path);
            fs.writeFile(path, data, 0, 0);
        } catch (Exception e) {
            // no existe -> crear y escribir
            fs.createFile(path, 0, 0, 600);
            fs.writeFile(path, data, 0, 0);
        }
    }

    // --------------
    // Accesores
    // --------------
    public void attachFS(File_System fs) {
        this.fs = fs;
    }

    public void setCurrentDir(String cwd) {
        this.currentDir = cwd;
    }

    public void setUser(int uid, int gid) {
        this.currentUser = uid;
        this.currentGroup = gid;
    }

    // --------------
    // Main util (ejecución directa)
    // --------------
    public static void main(String[] args) {
        CommandShell shell = new CommandShell();
        shell.runInteractive();
    }
}

