package FS_Keingell_Jhonner;

import FS_Keingell_Jhonner.Disk.DiskConfig;
import FS_Keingell_Jhonner.Disk.DiskFormatter;
import FS_Keingell_Jhonner.Disk.DiskDriver;
import java.io.BufferedReader;
import java.io.Console;
import java.io.InputStreamReader;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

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

    // contraseñas en memoria (username -> password)
    private final Map<String, String> passwordMap = new HashMap<>();

    // seguimiento de archivos abiertos por el shell: path -> OpenInfo
    private final Map<String, OpenInfo> openFiles = new ConcurrentHashMap<>();

    private final BufferedReader stdin = new BufferedReader(new InputStreamReader(System.in));
    private final Console console = System.console();

    public CommandShell() {
        // inicializar usuario root en memoria (si aún no hay FS montado)
        userMap.put("root", 0);
        uidToUser.put(0, "root");
        groupMap.put("root", 0);
        gidToGroup.put(0, "root");
        passwordMap.put("root", "root"); // contraseña por defecto 'root'
    }

    // Representación simple de archivo abierto
    private static class OpenInfo {
        public final int fd;
        public final long openedAt;
        public OpenInfo(int fd) { this.fd = fd; this.openedAt = System.currentTimeMillis(); }
    }

    // -----------------------
    // Loop interactivo
    // -----------------------
    public void runInteractive() {
        System.out.println("FS Shell (comandos: format, exit, useradd, groupadd, passwd, su, whoami, pwd, mkdir, rm, mv, ls, clear, cd, whereis, ln, touch, cat, chown, chgrp, chmod, openFile, closeFile, viewFCB, infoFS). Escribe 'help' para ayuda.");
        while (true) {
            try {
                System.out.print(prompt());
                String line = stdin.readLine();
                if (line == null) break;
                line = line.trim();
                if (line.isEmpty()) continue;
                if (line.equals("help")) { printHelp(); continue; }
                if (line.equals("exit") || line.equals("quit")) { cmdExit(new String[0]); }
                else executeLine(line);
            } catch (Exception e) {
                System.out.println("Error: " + e.getMessage());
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
        System.out.println(" usermod <users> <groupname>  - asigna usuarios a un grupo (root required)");
        System.out.println(" passwd <username>     - cambiar contraseña (root o el propio usuario)");
        System.out.println(" su [username]         - cambiar usuario (sin args -> root)");
        System.out.println(" whoami                - muestra usuario actual y full name");
        System.out.println(" pwd                   - muestra directorio actual");
        System.out.println(" mkdir name [name..]   - crea directorio(s)");
        System.out.println(" rm [-r] path          - elimina archivo o directorio (use -r para recursivo)");
        System.out.println(" mv src dst            - mueve o renombra archivo/directorio");
        System.out.println(" ls [-R] [path]        - lista directorio (use -R para recursivo)");
        System.out.println(" clear                 - limpia la pantalla");
        System.out.println(" cd <dir>              - cambia directorio");
        System.out.println(" whereis <filename>    - busca todas las rutas con ese nombre");
        System.out.println(" ln <source> <link>    - crea hard link (añade entrada que apunta al mismo inode)");
        System.out.println(" touch <filename>      - crea archivo vacío si no existe");
        System.out.println(" cat <filename>        - muestra contenido del archivo");
        System.out.println(" chown [-R] user path  - cambia propietario (solo root)");
        System.out.println(" chgrp [-R] group path - cambia grupo (solo root)");
        System.out.println(" chmod perms path      - cambia permisos (ej: 755)");
        System.out.println(" openFile filename     - abre archivo (registra en shell)");
        System.out.println(" note filename         - permite editar un archivo");
        System.out.println(" closeFile filename    - cierra archivo (registra en shell)");
        System.out.println(" viewFCB filename      - muestra FCB / metadatos del archivo");
        System.out.println(" infoFS                - información del filesystem (tamaños, usado, libre)");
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
            case "format": cmdFormat(args); break;
            case "exit": cmdExit(args); break;
            case "useradd": cmdUseradd(args); break;
            case "groupadd": cmdGroupadd(args); break;
            case "usermod": cmdUsermod(args); break;
            case "passwd": cmdPasswd(args); break;
            case "su": cmdSu(args); break;
            case "whoami": cmdWhoami(args); break;
            case "pwd": cmdPwd(args); break;
            case "mkdir": cmdMkdir(args); break;
            case "rm": cmdRm(args); break;
            case "mv": cmdMv(args); break;
            case "ls": cmdLs(args); break;
            case "clear": cmdClear(args); break;
            case "cd": cmdCd(args); break;
            case "whereis": cmdWhereis(args); break;
            case "ln": cmdLn(args); break;
            case "touch": cmdTouch(args); break;
            case "cat": cmdCat(args); break;
            case "chown": cmdChown(args); break;
            case "chgrp": cmdChgrp(args); break;
            case "chmod": cmdChmod(args); break;
            case "openFile": cmdOpenFile(args); break;
            case "closeFile": cmdCloseFile(args); break;
            case "note": cmdNote(args); break;
            case "viewFCB": cmdViewFCB(args); break;
            case "infoFS": cmdInfoFS(args); break;
            default:
                System.out.println("Comando no soportado por este shell mínimo: " + cmd);
        }
    }

    private String[] tokenize(String line) {
        return line.trim().split("\\s+");
    }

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
            
            // Asegurar permisos correctos del root directory "/"
            try {
                Inode rootInode = fs.inodes[0];
                rootInode.permissions = 755;  // drwxr-xr-x
                rootInode.owner = 0;
                rootInode.group = 0;
            } catch (Exception e) {
                System.out.println("Error ajustando permisos del root directory: " + e.getMessage());
            }

            // Crear /etc y /home y crear root home
            try { fs.createDirectory("/etc", 0, 0, 755); } catch (Exception ignore) {}
            try { fs.createDirectory("/home", 0, 0, 755); } catch (Exception ignore) {}
            try { fs.createDirectory("/home/root", 0, 0, 700); } catch (Exception ignore) {}

            // Pedir contraseña para root
            String rootPass = askPasswordTwice("Define contraseña para root: ");
            if (rootPass == null) {
                rootPass = "root";
                System.out.println("Usando contraseña por defecto 'root'");
            }

            // limpiar estructuras y registrar root
            userMap.clear();
            uidToUser.clear();
            groupMap.clear();
            gidToGroup.clear();
            passwordMap.clear();
            fullNameMap.clear();  // ← IMPORTANTÍSIMO: limpiar fullnames

            userMap.put("root", 0);
            uidToUser.put(0, "root");
            groupMap.put("root", 0);
            gidToGroup.put(0, "root");
            passwordMap.put("root", rootPass);
            fullNameMap.put("root", "Super Usuario Root");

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
    
    private final Map<String, String> fullNameMap = new HashMap<>();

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

            // guardar full name en memoria
            fullNameMap.put(username, fullname);

            // crear home: solo intentar si hay FS montado
            String homePath = "/home/" + username;
            if (fs != null) {
                try {
                    if (!pathExists("/home")) {
                        try { fs.createDirectory("/home", 0, 0, 755); } catch (Exception ignore) {}
                    }
                    if (!pathExists(homePath)) {
                        try {
                            fs.createDirectory(homePath, newUid, newGid, 700);
                        } catch (Exception e) {
                            // si falla la creación con el uid real, intento con root para no abortar
                            try { fs.createDirectory(homePath, 0, 0, 700); } catch (Exception ignore) {}
                        }
                    }
                } catch (Exception e) {
                    // no mostramos stacktrace; avisamos de forma amigable
                    System.out.println("Aviso: no se pudo crear home en el FS: " + e.getMessage());
                }
            }

            // persistir usuarios/grupos (escribe /etc/* en el FS si está montado)
            try {
                persistUsersAndGroups();
            } catch (Exception e) {
                // no imprimir stacktrace: solo aviso
                System.out.println("Aviso: no se pudo persistir /etc: " + e.getMessage());
            }

            System.out.println("Usuario creado: " + username + " (uid=" + newUid + ", gid=" + newGid + "), home=" + homePath);
        } catch (Exception e) {
            System.out.println("useradd error: " + e.getMessage());
        }
    }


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
        }
    }
    
    Map<String, Set<String>> userGroups = new HashMap<>();
    
    private void cmdUsermod(String[] args) {
        try {
            if (args.length < 2) {
                System.out.println("Uso: usermod <user1> [user2 ... userN] <groupname>");
                return;
            }

            if (currentUser != 0) {
                System.out.println("Solo root puede modificar usuarios.");
                return;
            }

            // El último argumento es el grupo
            String groupname = args[args.length - 1].trim();
            if (!groupMap.containsKey(groupname)) {
                System.out.println("Grupo no existe: " + groupname);
                return;
            }

            // Los argumentos anteriores son los usuarios
            for (int i = 0; i < args.length - 1; i++) {
                String username = args[i].trim();
                if (!userMap.containsKey(username)) {
                    System.out.println("Usuario no existe: " + username);
                    continue;
                }

                // Inicializar set de grupos si no existe
                userGroups.putIfAbsent(username, new HashSet<>());

                if (userGroups.get(username).contains(groupname)) {
                    System.out.println("Usuario " + username + " ya pertenece al grupo " + groupname);
                } else {
                    userGroups.get(username).add(groupname);
                    System.out.println("Usuario " + username + " agregado al grupo " + groupname);
                }
            }

            // Guardar cambios en /etc
            persistUsersAndGroups();

        } catch (Exception e) {
            System.out.println("usermod error: " + e.getMessage());
        }
    }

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
    
    private void cmdNote(String[] args) {
        if (args.length != 1) {
            System.out.println("Uso: note <archivo>");
            return;
        }
        if (fs == null) {
            System.out.println("Filesystem no montado.");
            return;
        }

        String path = resolvePath(args[0]);

        try {
            int inodeNum = fs.getInodeNumberFromPath(path);
            Inode inode = fs.inodes[inodeNum];

            // Verificar permisos de escritura (2 = write)
            if (!fs.checkPermission(inode, 2, currentUser, currentGroup)) {
                System.out.println("Permiso denegado: no se puede editar " + path);
                return;
            }

            // Leer contenido actual del archivo (si existe)
            byte[] data = fs.readFile(path);
            String content = data != null ? new String(data, StandardCharsets.UTF_8) : "";

            // Buffer para editar
            StringBuilder editorBuffer = new StringBuilder();
            editorBuffer.append(content);

            System.out.println("Editando " + path + " (Escribe ':exit' en una nueva línea para terminar)");
            System.out.println("=== Contenido actual ===");
            System.out.println(content);
            System.out.println("=======================");

            BufferedReader reader = new BufferedReader(new InputStreamReader(System.in));
            String line;

            while (true) {
                System.out.print("> ");
                line = reader.readLine();
                if (line == null) break;

                if (line.trim().equals(":exit")) {
                    break;
                }

                editorBuffer.append(line).append("\n");
            }

            // Preguntar si guardar cambios
            System.out.print("Guardar cambios? (s/n): ");
            String resp = reader.readLine();
            if (resp != null && (resp.equalsIgnoreCase("s") || resp.equalsIgnoreCase("y"))) {
                fs.writeFile(path, editorBuffer.toString().getBytes(StandardCharsets.UTF_8), currentUser, currentGroup);
                System.out.println("Archivo guardado: " + path);
            } else {
                System.out.println("Cambios descartados.");
            }

        } catch (Exception e) {
            System.out.println("note error: " + e.getMessage());
        }
    }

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

    private void cmdWhoami(String[] args) {
        try {
            // obtener username desde el uid actual
            String username = uidToUser.getOrDefault(currentUser, "unknown");

            // obtener fullname desde /etc/passwd o desde memoria
            String fullname = getFullNameFromEtcPasswd(username);

            System.out.println("username: " + username);
            System.out.println("fullname: " + fullname);

        } catch (Exception e) {
            System.out.println("whoami error: " + e.getMessage());
        }
    }


    private void cmdPwd(String[] args) {
        System.out.println(currentDir);
    }

    private void cmdMkdir(String[] args) {
        if (args.length == 0) {
            System.out.println("Uso: mkdir <dir1> [dir2] ...");
            return;
        }

        if (fs == null) {
            System.out.println("Error: no hay FS montado.");
            return;
        }

        for (String name : args) {
            String path = resolvePath(name);

            // obtener directorio padre
            String parent = "/";
            int idx = path.lastIndexOf('/');
            if (idx > 0) parent = path.substring(0, idx);

            try {
                int pInodeNum = fs.getInodeNumberFromPath(parent);
                Inode parentInode = fs.inodes[pInodeNum];

                // validar permiso de escritura en el directorio padre
                if (!canWrite(parentInode, currentUser, currentGroup)) {
                    System.out.println("mkdir: permiso denegado: " + parent);
                    continue;
                }

                fs.createDirectory(path, currentUser, currentGroup, 755);
                System.out.println("Directorio creado: " + path);

            } catch (Exception e) {
                System.out.println("mkdir error (" + name + "): " + e.getMessage());
            }
        }
    }

   private boolean canWrite(Inode inode, int uid, int gid) {
       int perm = inode.permissions;

       // owner
       if (inode.owner == uid) {
           return (perm & 0200) != 0;  // write owner
       }

       // group
       if (inode.group == gid) {
           return (perm & 0020) != 0;  // write group
       }

       // others
       return (perm & 0002) != 0;      // write others
   }

    private void cmdRm(String[] args) {
        if (args.length < 1 || args.length > 2) {
            System.out.println("Uso: rm [-R] <archivo|directorio>");
            return;
        }

        if (fs == null) {
            System.out.println("Error: no hay FS montado.");
            return;
        }

        boolean recursive = false;
        int idx = 0;

        // Detectar flag -R
        if (args[0].equals("-R") || args[0].equals("-r")) {
            recursive = true;
            idx = 1;
        }

        if (idx >= args.length) {
            System.out.println("Uso: rm [-R] <archivo|directorio>");
            return;
        }

        // Ruta del archivo/directorio
        String path = resolvePath(args[idx]);

        try {
            int inodeNum = fs.getInodeNumberFromPath(path);
            Inode inode = fs.inodes[inodeNum];

            // Obtener directorio padre
            String parent = "/";
            int pos = path.lastIndexOf('/');
            if (pos > 0) parent = path.substring(0, pos);

            int parentInodeNum = fs.getInodeNumberFromPath(parent);
            Inode parentInode = fs.inodes[parentInodeNum];

            // Verificar permisos de escritura sobre el padre
            if (!canWrite(parentInode, currentUser, currentGroup)) {
                System.out.println("rm: permiso denegado: " + path);
                return;
            }

            // Si es directorio
            if (inode.isDirectory) {
                try {
                    fs.deleteDirectory(path, recursive, currentUser, currentGroup);
                    System.out.println("Directorio eliminado: " + path);
                } catch (Exception e) {
                    System.out.println("rm error: " + e.getMessage());
                }
                return;
            }

            // Si es archivo
            try {
                fs.deleteFile(path, currentUser, currentGroup);
                System.out.println("Archivo eliminado: " + path);
            } catch (Exception e) {
                System.out.println("rm error: " + e.getMessage());
            }

        } catch (Exception e) {
            System.out.println("rm error: " + e.getMessage());
        }
    }

    private void cmdMv(String[] args) {
        if (args.length != 2) {
            System.out.println("Uso: mv <src> <dst>");
            return;
        }
        if (fs == null) {
            System.out.println("Filesystem no montado.");
            return;
        }

        try {
            String srcPath = resolvePath(args[0]);
            String dstPath = resolvePath(args[1]);

            // validar existencia de src
            int srcIno = fs.getInodeNumberFromPath(srcPath);
            Inode srcInode = fs.getInode(srcPath);
            if (srcInode == null) { System.out.println("mv error: origen no existe."); return; }

            // padres y nombres
            String srcParent = srcPath.substring(0, srcPath.lastIndexOf("/"));
            if (srcParent.isEmpty()) srcParent = "/";
            String srcName = srcPath.substring(srcPath.lastIndexOf("/") + 1);

            // Si dst existe y es directorio -> mover dentro
            boolean dstExists = true;
            Inode dstInode = null;
            try { dstInode = fs.getInode(dstPath); }
            catch (Exception ex) { dstExists = false; }

            // Si dst es directorio: mover dentro (dst/ srcName)
            if (dstExists && dstInode != null && dstInode.isDirectory) {
                String newPath = dstPath.equals("/") ? "/" + srcName : dstPath + "/" + srcName;

                // permiso: escritura en el padre destino y en el padre origen
                int dstParentIno = fs.getInodeNumberFromPath(dstPath);
                Inode dstParentInode = fs.inodes[dstParentIno];
                int srcParentIno = fs.getInodeNumberFromPath(srcParent);
                Inode srcParentInode = fs.inodes[srcParentIno];

                if (!canWrite(srcParentInode, currentUser, currentGroup)) {
                    System.out.println("mv: permiso denegado en directorio origen: " + srcParent);
                    return;
                }
                if (!canWrite(dstParentInode, currentUser, currentGroup)) {
                    System.out.println("mv: permiso denegado en directorio destino: " + dstPath);
                    return;
                }

                // evitar nombre duplicado en dst
                List<DirectoryEntry> dstEntries = fs.readDirectory(dstParentIno);
                for (DirectoryEntry e : dstEntries) {
                    if (e.name.equals(srcName)) { System.out.println("mv error: destino ya contiene un elemento con ese nombre"); return; }
                }

                // realizar move: agregar en dst, remover en src parent
                dstEntries.add(new DirectoryEntry(srcName, srcIno));
                fs.writeDirectory(dstParentIno, dstEntries);

                List<DirectoryEntry> srcEntries = fs.readDirectory(srcParentIno);
                srcEntries.removeIf(e -> e.name.equals(srcName));
                fs.writeDirectory(srcParentIno, srcEntries);

                System.out.println("Movido: " + srcPath + " -> " + newPath);
                return;
            }

            // Si dst no existe -> tratar como rename/move a nuevo nombre (dst puede incluir otro parent)
            String dstParent = dstPath.substring(0, dstPath.lastIndexOf("/"));
            if (dstParent.isEmpty()) dstParent = "/";
            String dstName = dstPath.substring(dstPath.lastIndexOf("/") + 1);

            int dstParentIno = fs.getInodeNumberFromPath(dstParent);
            Inode dstParentInode = fs.inodes[dstParentIno];
            int srcParentIno = fs.getInodeNumberFromPath(srcParent);
            Inode srcParentInode = fs.inodes[srcParentIno];

            // permisos: escritura en ambos padres (si son distintos)
            if (!canWrite(srcParentInode, currentUser, currentGroup)) {
                System.out.println("mv: permiso denegado en directorio origen: " + srcParent);
                return;
            }
            if (!canWrite(dstParentInode, currentUser, currentGroup)) {
                System.out.println("mv: permiso denegado en directorio destino: " + dstParent);
                return;
            }

            // evitar mover directorio dentro de su propio subárbol
            String normalizedSrc = normalizePath(srcPath);
            String normalizedDstParent = normalizePath(dstParent);
            if (srcInode.isDirectory && (normalizedDstParent + "/").startsWith(normalizedSrc + "/")) {
                System.out.println("mv error: no se puede mover un directorio dentro de su propio subdirectorio");
                return;
            }

            // verificar que dstName no exista en dstParent
            List<DirectoryEntry> dstParentEntries = fs.readDirectory(dstParentIno);
            for (DirectoryEntry e : dstParentEntries) {
                if (e.name.equals(dstName)) { System.out.println("mv error: destino ya existe: " + dstName); return; }
            }

            // añadir entrada en dstParent y eliminar en srcParent
            dstParentEntries.add(new DirectoryEntry(dstName, srcIno));
            fs.writeDirectory(dstParentIno, dstParentEntries);

            List<DirectoryEntry> srcParentEntries = fs.readDirectory(srcParentIno);
            srcParentEntries.removeIf(e -> e.name.equals(srcName));
            fs.writeDirectory(srcParentIno, srcParentEntries);

            System.out.println("Renombrado/movido: " + srcPath + " -> " + dstPath);

        } catch (Exception e) {
            System.out.println("mv error: " + e.getMessage());
        }
    }

    private void cmdLs(String[] args) {
        if (fs == null) {
            System.out.println("Filesystem no montado.");
            return;
        }
        boolean recursive = false;
        String path = currentDir;
        for (String a : args) {
            if (a.equals("-R") || a.equals("-r")) recursive = true;
            else path = resolvePath(a);
        }

        try {
            try {
                Inode maybe = fs.getInode(path);
                if (maybe != null && !maybe.isDirectory) {
                    String name = path.equals("/") ? "/" : path.substring(path.lastIndexOf("/") + 1);
                    System.out.println(name);
                    return;
                }
            } catch (Exception ignore) {}

            if (recursive) {
                lsRecursive(path, 0);
            } else {
                List<DirectoryEntry> entries = fs.listDirectory(path);
                List<String> names = new ArrayList<>();
                for (DirectoryEntry e : entries) {
                    if (e.name.equals(".") || e.name.equals("..")) continue;
                    names.add(e.name);
                }
                Collections.sort(names, String.CASE_INSENSITIVE_ORDER);
                for (String name : names) {
                    String childPath = path.equals("/") ? ("/" + name) : (path + "/" + name);
                    try {
                        Inode inode = fs.getInode(childPath);
                        if (inode != null && inode.isDirectory) System.out.println(name + "/");
                        else System.out.println(name);
                    } catch (Exception ex) {
                        System.out.println(name);
                    }
                }
            }
        } catch (Exception e) {
            System.out.println("ls error: " + e.getMessage());
        }
    }

    private void lsRecursive(String path, int depth) {
        try {
            indentPrint(depth, path + ":");
            List<DirectoryEntry> entries = fs.listDirectory(path);

            List<String> names = new ArrayList<>();
            for (DirectoryEntry e : entries) {
                if (e.name.equals(".") || e.name.equals("..")) continue;
                names.add(e.name);
            }
            Collections.sort(names, String.CASE_INSENSITIVE_ORDER);

            for (String name : names) {
                String childPath = path.equals("/") ? ("/" + name) : (path + "/" + name);
                try {
                    Inode inode = fs.getInode(childPath);
                    if (inode != null && inode.isDirectory) indentPrint(depth, name + "/");
                    else indentPrint(depth, name);
                } catch (Exception ex) {
                    indentPrint(depth, name + " (error)");
                }
            }

            for (String name : names) {
                String childPath = path.equals("/") ? ("/" + name) : (path + "/" + name);
                try {
                    Inode inode = fs.getInode(childPath);
                    if (inode != null && inode.isDirectory) {
                        lsRecursive(childPath, depth + 1);
                    }
                } catch (Exception ex) { }
            }
        } catch (Exception e) {
            indentPrint(depth, "[lsRecursive error: " + e.getMessage() + "]");
        }
    }

    private void indentPrint(int depth, String s) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < depth; i++) sb.append("  ");
        sb.append(s);
        System.out.println(sb.toString());
    }

    private void cmdClear(String[] args) {
        final String ESC = "\033[H\033[2J";
        System.out.print(ESC);
        System.out.flush();
    }

    private void cmdCd(String[] args) {
        if (args.length == 0) {
            String home = "/home/" + getUsernameForUid(currentUser);
            if (fs != null) {
                try {
                    Inode ino = fs.getInode(home);
                    if (ino != null && ino.isDirectory) { currentDir = home; return; }
                } catch (Exception ignore) {}
            }
            currentDir = "/";
            return;
        }
        String target = args[0];
        String path = resolvePath(target);
        if (fs == null) {
            System.out.println("Filesystem no montado.");
            return;
        }
        try {
            Inode inode = fs.getInode(path);
            if (inode == null || !inode.isDirectory) {
                System.out.println("cd: no es un directorio: " + path);
                return;
            }
            currentDir = normalizePath(path);
        } catch (Exception e) {
            System.out.println("cd error: " + e.getMessage());
        }
    }

    private void cmdWhereis(String[] args) {
        if (args.length != 1) { System.out.println("Uso: whereis <filename>"); return; }
        if (fs == null) { System.out.println("Filesystem no montado."); return; }
        String name = args[0];
        List<String> results = new ArrayList<>();
        try {
            whereisRecursive("/", name, results);
            if (results.isEmpty()) {
                System.out.println("No se encontraron coincidencias para: " + name);
            } else {
                for (String r : results) System.out.println(r);
            }
        } catch (Exception e) {
            System.out.println("whereis error: " + e.getMessage());
        }
    }

    private void whereisRecursive(String path, String targetName, List<String> out) {
        try {
            List<DirectoryEntry> entries = fs.listDirectory(path);
            for (DirectoryEntry e : entries) {
                if (e.name.equals(".") || e.name.equals("..")) continue;
                String childPath = path.equals("/") ? ("/" + e.name) : (path + "/" + e.name);
                if (e.name.equals(targetName)) out.add(childPath);
                try {
                    Inode inode = fs.getInode(childPath);
                    if (inode != null && inode.isDirectory) whereisRecursive(childPath, targetName, out);
                } catch (Exception ex) { }
            }
        } catch (Exception e) { }
    }

    private void cmdLn(String[] args) {
        if (args.length != 2) {
            System.out.println("Uso: ln <source> <linkpath>");
            return;
        }
        if (fs == null) {
            System.out.println("Filesystem no montado.");
            return;
        }

        String src = resolvePath(args[0]);
        String link = resolvePath(args[1]);

        try {
            // 1) Obtener inode del archivo origen
            int srcIno = fs.getInodeNumberFromPath(src);
            Inode srcInode = fs.inodes[srcIno];

            // 1.a: NO permitir enlaces a directorios (muy importante)
            if (srcInode.isDirectory) {
                System.out.println("ln error: no se permiten enlaces a directorios");
                return;
            }

            // 2) Determinar directorio destino
            String linkParent = link.substring(0, link.lastIndexOf("/"));
            if (linkParent.isEmpty()) linkParent = "/";
            String linkName = link.substring(link.lastIndexOf("/") + 1);

            int parentIno = fs.getInodeNumberFromPath(linkParent);
            Inode parentInode = fs.inodes[parentIno];

            // 2.a: Verificar permisos en el directorio destino (escribir + ejecutar)
            if (!canAccessDir(parentInode, currentUser, currentGroup, false)) {
                System.out.println("Permiso denegado: no puede crear enlace en " + linkParent);
                return;
            }

            // 3) Verificar que el nombre destino no exista
            List<DirectoryEntry> entries = fs.readDirectory(parentIno);
            for (DirectoryEntry e : entries) {
                if (e.name.equals(linkName)) {
                    System.out.println("ln error: destino ya existe");
                    return;
                }
            }

            // 4) Agregar nueva entrada apuntando al mismo inode
            entries.add(new DirectoryEntry(linkName, srcIno));
            fs.writeDirectory(parentIno, entries);

            System.out.println("Vínculo creado: " + link + " -> " + src);

        } catch (Exception e) {
            System.out.println("ln error: " + e.getMessage());
        }
    }


    private void cmdTouch(String[] args) {
        if (args.length != 1) { System.out.println("Uso: touch <filename>"); return; }
        if (fs == null) { System.out.println("Filesystem no montado."); return; }
        String path = resolvePath(args[0]);
        try {
            try {
                Inode existing = fs.getInode(path);
                System.out.println("Archivo ya existe: " + path);
                return;
            } catch (Exception ignore) { }
            fs.createFile(path, currentUser, currentGroup, 600);
            fs.writeFile(path, new byte[0], currentUser, currentGroup);
            System.out.println("Archivo creado: " + path);
        } catch (Exception e) {
            System.out.println("touch error: " + e.getMessage());
        }
    }

    private void cmdCat(String[] args) {
        if (args.length != 1) { System.out.println("Uso: cat <filename>"); return; }
        if (fs == null) { System.out.println("Filesystem no montado."); return; }
        String path = resolvePath(args[0]);
        try {
            byte[] data = fs.readFile(path);
            if (data == null) { System.out.println(""); return; }
            String s = new String(data, StandardCharsets.UTF_8);
            System.out.print(s); System.out.println();
        } catch (Exception e) {
            System.out.println("cat error: " + e.getMessage());
        }
    }

    private void cmdChown(String[] args) {
        if (args.length < 2) { System.out.println("Uso: chown [-R] <username> <path>"); return; }
        if (fs == null) { System.out.println("Filesystem no montado."); return; }

        boolean recursive = false;
        int idx = 0;
        if (args[0].equals("-R") || args[0].equals("-r")) { recursive = true; idx = 1; }
        if (idx + 2 > args.length) { System.out.println("Uso: chown [-R] <username> <path>"); return; }

        String username = args[idx];
        String path = resolvePath(args[idx + 1]);

        if (currentUser != 0) { System.out.println("Solo root puede cambiar propietarios."); return; }
        if (!userMap.containsKey(username)) { System.out.println("Usuario no existe: " + username); return; }
        int newUid = userMap.get(username);

        try {
            changeOwnerRecursive(path, newUid, recursive);
            System.out.println("Propietario cambiado a " + username + " en " + path + (recursive ? " (recursivo)" : ""));
        } catch (Exception e) {
            System.out.println("chown error: " + e.getMessage());
        }
    }

    private void changeOwnerRecursive(String path, int newUid, boolean recursive) throws Exception {
        int inoNumber = fs.getInodeNumberFromPath(path);
        Inode inode = fs.getInode(path);
        if (inode == null) throw new Exception("Inode no existe en " + path);

        inode.owner = newUid;
        fs.writeInode(inoNumber);

        if (recursive && inode.isDirectory) {
            List<DirectoryEntry> entries = fs.readDirectory(inoNumber);
            for (DirectoryEntry e : entries) {
                if (e.name.equals(".") || e.name.equals("..")) continue;
                String childPath = path.equals("/") ? ("/" + e.name) : (path + "/" + e.name);
                changeOwnerRecursive(childPath, newUid, true);
            }
        }
    }

    private void cmdChgrp(String[] args) {
        if (args.length < 2) { System.out.println("Uso: chgrp [-R] <groupname> <path>"); return; }
        if (fs == null) { System.out.println("Filesystem no montado."); return; }

        boolean recursive = false;
        int idx = 0;
        if (args[0].equals("-R") || args[0].equals("-r")) { recursive = true; idx = 1; }
        if (idx + 2 > args.length) { System.out.println("Uso: chgrp [-R] <groupname> <path>"); return; }

        String groupname = args[idx];
        String path = resolvePath(args[idx + 1]);

        if (currentUser != 0) { System.out.println("Solo root puede cambiar grupos."); return; }
        if (!groupMap.containsKey(groupname)) { System.out.println("Grupo no existe: " + groupname); return; }
        int newGid = groupMap.get(groupname);

        try {
            changeGroupRecursive(path, newGid, recursive);
            System.out.println("Grupo cambiado a " + groupname + " en " + path + (recursive ? " (recursivo)" : ""));
        } catch (Exception e) {
            System.out.println("chgrp error: " + e.getMessage());
        }
    }

    private void changeGroupRecursive(String path, int newGid, boolean recursive) throws Exception {
        int inoNumber = fs.getInodeNumberFromPath(path);
        Inode inode = fs.getInode(path);
        if (inode == null) throw new Exception("Inode no existe en " + path);

        inode.group = newGid;
        fs.writeInode(inoNumber);

        if (recursive && inode.isDirectory) {
            List<DirectoryEntry> entries = fs.readDirectory(inoNumber);
            for (DirectoryEntry e : entries) {
                if (e.name.equals(".") || e.name.equals("..")) continue;
                String childPath = path.equals("/") ? ("/" + e.name) : (path + "/" + e.name);
                changeGroupRecursive(childPath, newGid, true);
            }
        }
    }

    private void cmdChmod(String[] args) {
        if (args.length != 2) { System.out.println("Uso: chmod <perms> <path>"); return; }
        if (fs == null) { System.out.println("Filesystem no montado."); return; }
        String permStr = args[0];
        String path = resolvePath(args[1]);
        try {
            int perms = Integer.parseInt(permStr);
            if (perms < 0 || perms > 777) { System.out.println("Permisos inválidos"); return; }
            int inoNum = fs.getInodeNumberFromPath(path);
            Inode inode = fs.getInode(path);
            if (inode == null) { System.out.println("No existe: " + path); return; }
            inode.permissions = perms;
            fs.writeInode(inoNum);
            System.out.println("Permisos cambiados a " + perms + " en " + path);
        } catch (NumberFormatException nfe) {
            System.out.println("chmod: permisos deben ser numéricos, ej: 755");
        } catch (Exception e) {
            System.out.println("chmod error: " + e.getMessage());
        }
    }

    private void cmdOpenFile(String[] args) {
        if (args.length != 1) { System.out.println("Uso: openFile <filename>"); return; }
        if (fs == null) { System.out.println("Filesystem no montado."); return; }
        String path = resolvePath(args[0]);
        try {
            int fd = fs.open(path, currentUser, currentGroup);
            openFiles.put(path, new OpenInfo(fd));
            System.out.println("Archivo abierto: " + path + " (fd=" + fd + ")");
        } catch (Exception e) {
            System.out.println("openFile error: " + e.getMessage());
        }
    }

    private void cmdCloseFile(String[] args) {
        if (args.length != 1) { System.out.println("Uso: closeFile <filename>"); return; }
        if (fs == null) { System.out.println("Filesystem no montado."); return; }
        String path = resolvePath(args[0]);
        try {
            // sólo cerramos si lo abrimos con openFile y está en map
            if (!openFiles.containsKey(path)) {
                // intentar cerrar igualmente por si se abrió por otro medio
                try {
                    fs.close(path);
                    System.out.println("Archivo cerrado (no estaba en registro local): " + path);
                } catch (Exception e) {
                    System.out.println("closeFile: archivo no abierto o error: " + e.getMessage());
                }
                return;
            }
            fs.close(path);
            openFiles.remove(path);
            System.out.println("Archivo cerrado: " + path);
        } catch (Exception e) {
            System.out.println("closeFile error: " + e.getMessage());
        }
    }

    private void cmdViewFCB(String[] args) {
        if (args.length != 1) { System.out.println("Uso: viewFCB <filename>"); return; }
        if (fs == null) { System.out.println("Filesystem no montado."); return; }
        String path = resolvePath(args[0]);
        try {
            int inoNum = fs.getInodeNumberFromPath(path);
            Inode inode = fs.getInode(path);
            if (inode == null) { System.out.println("No existe: " + path); return; }

            System.out.println("=== FCB: " + path + " (inode=" + inoNum + ") ===");
            System.out.println("Nombre: " + (path.equals("/") ? "/" : path.substring(path.lastIndexOf("/") + 1)));
            String ownerName = uidToUser.getOrDefault(inode.owner, getUsernameForUid(inode.owner));
            String groupName = gidToGroup.getOrDefault(inode.group, String.valueOf(inode.group));
            System.out.println("Owner: " + ownerName + " (uid=" + inode.owner + ")");
            System.out.println("Group: " + groupName + " (gid=" + inode.group + ")");
            System.out.println("Permisos: " + inode.permissions);
            System.out.println("Tipo: " + (inode.isDirectory ? "DIRECTORIO" : "ARCHIVO"));
            System.out.println("Tamaño: " + inode.size + " bytes");
            System.out.println("Creación: " + new Date(inode.ctime).toString());
            System.out.println("Modificación: " + new Date(inode.mtime).toString());
            boolean isOpen = openFiles.containsKey(path);
            System.out.println("Abierto (según shell): " + (isOpen ? "Sí (fd=" + openFiles.get(path).fd + ")" : "No"));

            // Ubicación: direct pointers
            System.out.println("Punteros directos:");
            for (int i = 0; i < inode.direct.length; i++) {
                System.out.println("  direct[" + i + "] = " + inode.direct[i]);
            }
            System.out.println("Indirecto: " + inode.indirect);
            if (inode.indirect >= 0) {
                try {
                    DiskDriver dd = fs.disk;
                    byte[] block = dd.readBlock(inode.indirect);
                    ByteBuffer bb = ByteBuffer.wrap(block);
                    int entries = block.length / 4;
                    System.out.print("  Indirect pointers: ");
                    List<Integer> ptrs = new ArrayList<>();
                    for (int i = 0; i < entries; i++) {
                        int p = bb.getInt();
                        if (p >= 0) ptrs.add(p);
                    }
                    if (ptrs.isEmpty()) System.out.println("(vacío)");
                    else {
                        for (int p : ptrs) System.out.print(p + " ");
                        System.out.println();
                    }
                } catch (Exception e) {
                    System.out.println("  (error leyendo bloque indirecto: " + e.getMessage() + ")");
                }
            }

        } catch (Exception e) {
            System.out.println("viewFCB error: " + e.getMessage());
        }
    }

    private void cmdInfoFS(String[] args) {
        if (fs == null) { System.out.println("Filesystem no montado."); return; }
        try {
            Superblock sb = fs.sb;
            if (sb == null) { System.out.println("No hay superblock cargado."); return; }
            int blockSize = sb.blockSize;
            int totalBlocks = sb.totalBlocks;
            long totalBytes = (long) blockSize * totalBlocks;

            // contar bloques usados a partir del bitmap
            int used = 0;
            if (fs.bitmap != null) {
                for (int i = 0; i < sb.totalBlocks; i++) {
                    if (fs.bitmap.isUsed(i)) used++;
                }
            }
            int free = totalBlocks - used;
            long usedBytes = (long) used * blockSize;
            long freeBytes = (long) free * blockSize;

            System.out.println("=== FileSystem info ===");
            System.out.println("Total blocks: " + totalBlocks);
            System.out.println("Block size: " + blockSize + " bytes");
            System.out.println("Total size: " + (totalBytes / (1024L * 1024L)) + " MB (" + totalBytes + " bytes)");
            System.out.println("Used blocks: " + used + " (" + (usedBytes / (1024L * 1024L)) + " MB)");
            System.out.println("Free blocks: " + free + " (" + (freeBytes / (1024L * 1024L)) + " MB)");
            System.out.println("Inodes reserved: " + sb.inodesReserved);
            System.out.println("Bitmap start: " + sb.bitmapStart + " (" + sb.bitmapBlocks + " blocks)");
            System.out.println("Inode start: " + sb.inodeStart + " (" + sb.inodeBlocks + " blocks)");
            System.out.println("Data start: " + sb.dataStart);
        } catch (Exception e) {
            System.out.println("infoFS error: " + e.getMessage());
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
            while (true) {
                String p1 = askPassword(prompt);
                if (p1 == null) return null; // usuario canceló

                String p2 = askPassword("Confirmar contraseña: ");
                if (p2 == null) return null; // usuario canceló

                if (p1.equals(p2)) {
                    return p1;
                } else {
                    System.out.println("Contraseñas no son iguales. Intenta nuevamente.");
                    // continúa el loop y vuelve a pedir ambas contraseñas
                }
            }
        } catch (Exception e) {
            return null;
        }
    }

    private void persistUsersAndGroups() {
        try {
            if (fs == null) return;

            // asegurarnos de que /etc exista
            try { if (!pathExists("/etc")) fs.createDirectory("/etc", 0, 0, 755); } catch (Exception ignore) {}

            // /etc/passwd : lines: username:uid:gid:fullname:home
            StringBuilder passwdSb = new StringBuilder();
            for (Map.Entry<String, Integer> e : userMap.entrySet()) {
                String uname = e.getKey();
                int uid = e.getValue();
                int gid = groupMap.getOrDefault(uname, uid);
                String fullname = fullNameMap.getOrDefault(uname, "");
                String home = "/home/" + uname;
                passwdSb.append(uname).append(":")
                        .append(uid).append(":")
                        .append(gid).append(":")
                        .append(fullname).append(":")
                        .append(home).append("\n");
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

            // escribir/crear archivos en FS (writeOrCreateFileInFs maneja existencia)
            writeOrCreateFileInFs("/etc/passwd", passwdSb.toString().getBytes(StandardCharsets.UTF_8));
            writeOrCreateFileInFs("/etc/shadow", shadowSb.toString().getBytes(StandardCharsets.UTF_8));
            writeOrCreateFileInFs("/etc/group", groupSb.toString().getBytes(StandardCharsets.UTF_8));

        } catch (Exception ex) {
            // Mostrar mensaje legible sin traza larga
            System.out.println("persistUsersAndGroups error: " + ex.getMessage());
        }
    }

    private void writeOrCreateFileInFs(String path, byte[] data) throws Exception {
        if (fs == null) throw new IllegalStateException("FS no montado");
        try {
            if (pathExists(path)) {
                fs.writeFile(path, data, 0, 0);
            } else {
                // crear carpeta padre si hace falta
                String parent = path.substring(0, path.lastIndexOf("/"));
                if (parent == null || parent.isEmpty()) parent = "/";
                if (!pathExists(parent)) {
                    // intentar crear padres recursivamente (simple)
                    try { fs.createDirectory(parent, 0, 0, 755); } catch (Exception ignore) {}
                }
                fs.createFile(path, 0, 0, 600);
                fs.writeFile(path, data, 0, 0);
            }
        } catch (Exception e) {
            // relanzar para que el llamador decida, pero no imprimir stacktrace
            throw new Exception("writeOrCreateFileInFs: " + e.getMessage(), e);
        }
    }

    // ---------- Rutas y utilidades ----------
    public void attachFS(File_System fs) { this.fs = fs; }
    public void setCurrentDir(String cwd) { this.currentDir = normalizePath(cwd); }
    public void setUser(int uid, int gid) { this.currentUser = uid; this.currentGroup = gid; }

    private String resolvePath(String p) {
        if (p == null || p.isEmpty()) return currentDir;
        if (p.startsWith("/")) return normalizePath(p);
        if (currentDir.equals("/")) return normalizePath("/" + p);
        return normalizePath(currentDir + "/" + p);
    }

    private String normalizePath(String p) {
        if (p == null || p.isEmpty()) return "/";
        boolean absolute = p.startsWith("/");
        String[] parts = p.split("/");
        LinkedList<String> stack = new LinkedList<>();
        for (String seg : parts) {
            if (seg.isEmpty() || seg.equals(".")) continue;
            if (seg.equals("..")) {
                if (!stack.isEmpty()) stack.removeLast();
                continue;
            }
            stack.add(seg);
        }
        StringBuilder sb = new StringBuilder();
        if (absolute) sb.append("/");
        Iterator<String> it = stack.iterator();
        while (it.hasNext()) {
            sb.append(it.next());
            if (it.hasNext()) sb.append("/");
        }
        String res = sb.toString();
        if (res.isEmpty()) return "/";
        return res;
    }
    
    private boolean pathExists(String path) {
        if (fs == null) return false;
        try {
            fs.getInodeNumberFromPath(path);  // NO imprime trazas internas
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private String getFullNameFromEtcPasswd(String username) {
        if (fs == null) return "";
        try {
            if (!pathExists("/etc/passwd")) return "";

            byte[] data = fs.readFile("/etc/passwd");
            if (data == null) return "";

            String s = new String(data, StandardCharsets.UTF_8);
            String[] lines = s.split("\n");
            for (String L : lines) {
                if (L.trim().isEmpty()) continue;
                String[] f = L.split(":", 5);
                if (f.length >= 5 && f[0].equals(username)) {
                    return f[3]; // campo fullname
                }
            }
        } catch (Exception e) {
            // silencioso: si algo falla devolvemos vacío
        }
        // fallback al mapa local si existe
        return fullNameMap.getOrDefault(username, "");
    }


    private String getUsernameForUid(int uid) {
        if (fs != null) {
            try {
                // Verificar existencia antes de acceder
                if (!pathExists("/etc/passwd")) {
                    return uidToUser.getOrDefault(uid, "uid" + uid);
                }

                byte[] data = fs.readFile("/etc/passwd");
                if (data != null) {
                    String s = new String(data, StandardCharsets.UTF_8);
                    String[] lines = s.split("\n");
                    for (String L : lines) {
                        if (L.trim().isEmpty()) continue;
                        String[] f = L.split(":", 5);
                        if (f.length >= 2) {
                            try {
                                int u = Integer.parseInt(f[1].trim());
                                if (u == uid) return f[0];
                            } catch (NumberFormatException ex) { }
                        }
                    }
                }
            } catch (Exception e) {
                // Silenciar errores (no mostrar nada)
            }
        }
        return uidToUser.getOrDefault(uid, "uid" + uid);
    }

    private boolean canAccessDir(Inode inode, int currentUser, int currentGroup, boolean forListing) {
        if (inode == null) return false;
        int req = 1;
        if (forListing) req |= 4;
        else req |= 2;
        int perm = inode.permissions;
        int ownerPerm = (perm / 100) % 10;
        int groupPerm = (perm / 10) % 10;
        int otherPerm = perm % 10;

        int permBits;
        if (currentUser == inode.owner) permBits = ownerPerm;
        else if (currentGroup == inode.group) permBits = groupPerm;
        else permBits = otherPerm;

        return (permBits & req) == req;
    }

    // ---------- main util (ejecución directa) ----------
    public static void main(String[] args) {
        CommandShell shell = new CommandShell();
        shell.runInteractive();
    }
}
