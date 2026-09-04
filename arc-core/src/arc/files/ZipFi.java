package arc.files;

import arc.Files.*;
import arc.struct.*;
import arc.util.*;

import java.io.*;
import java.util.*;
import java.util.zip.*;

/** A FileHandle meant for easily representing and reading the contents of a zip/jar file.*/
public class ZipFi extends Fi{
    private @Nullable ZipFi[] children;
    private @Nullable ZipFi parent;
    private String path;

    private Seq<ZipFi> allFiles, allDirectories;

    // PATCHED (TeaVM backend): java.util.zip.ZipFile requires random-access
    // file IO, which TeaVM's virtual java.io File API cannot provide -- the
    // archive's bytes live in the backend's in-memory/IndexedDB VFS anyway.
    // The zip is instead parsed once, eagerly, with ZipInputStream into a
    // name -> bytes map shared by every node of the tree; directory entries
    // are implicit (synthesized from path prefixes, as upstream does).
    // Everything else mirrors the upstream implementation.
    private final ZipData data;
    private final @Nullable String entryName;

    /** Shared parsed contents of one archive; the root owns it. */
    private static class ZipData{
        final ObjectMap<String, byte[]> files = new ObjectMap<>();
        final Seq<String> names = new Seq<>();
    }

    public ZipFi(Fi zipFileLoc){
        super(new File(""), FileType.absolute);
        entryName = null;
        data = new ZipData();

        try{
            path = "";

            try(ZipInputStream zin = new ZipInputStream(new ByteArrayInputStream(zipFileLoc.readBytes()))){
                ZipEntry ze;
                byte[] buf = new byte[8192];
                while((ze = zin.getNextEntry()) != null){
                    String name = ze.getName().replace('\\', '/');
                    if(name.isEmpty() || name.endsWith("/")) continue; // directory entry
                    ByteArrayOutputStream out = new ByteArrayOutputStream();
                    int n;
                    while((n = zin.read(buf)) > 0) out.write(buf, 0, n);
                    zin.closeEntry();
                    data.files.put(name, out.toByteArray());
                    data.names.add(name);
                }
            }
            ObjectSet<String> fileNames = ObjectSet.with(data.names.toArray(String.class));

            Seq<String> names = data.names;
            ObjectSet<String> paths = new ObjectSet<>();

            for(String path : names){
                paths.add(path);
                while(path.contains("/") && !path.equals("/") && path.substring(0, path.length() - 1).contains("/")){
                    int index = path.endsWith("/") ? path.substring(0, path.length() - 1).lastIndexOf('/') : path.lastIndexOf('/');
                    path = path.substring(0, index);
                    paths.add(path.endsWith("/") ? path : path + "/");
                }
            }

            if(paths.contains("/")){
                file = new File("/");
                paths.remove("/");
            }

            allFiles = new Seq<>();
            allDirectories = new Seq<>();

            for(String s : paths){
                ZipFi file = new ZipFi(s, fileNames.contains(s), data, allFiles, allDirectories);
                allFiles.add(file);

                if(file.isDirectory()){
                    allDirectories.add(file);
                }
            }

            allFiles.add(this);
            allDirectories.add(this);

            parent = null;
        }catch(IOException e){
            throw new ArcRuntimeException(e);
        }
    }

    private static int countSlashes(String str){
        int sum = 0;
        for(int i = 0; i < str.length(); i++){
            if(str.charAt(i) == '/') sum ++;
        }
        return sum;
    }

    private ZipFi(String name, boolean isFile, ZipData data, Seq<ZipFi> allFiles, Seq<ZipFi> allDirectories){
        super(new File(name), FileType.absolute);
        this.allDirectories = allDirectories;
        this.allFiles = allFiles;
        this.path = name.replace('\\', '/');
        this.entryName = isFile ? path : null;
        this.data = data;
    }

    @Override
    public boolean delete(){
        // PATCHED (TeaVM backend): nothing to close -- contents are in memory.
        return true;
    }

    @Override
    public boolean exists(){
        return true;
    }

    @Override
    public Fi child(String name){
        //trigger cache
        list();

        for(ZipFi child : children){
            if(child.name().equals(name)){
                return child;
            }
        }

        return new Fi(new File(file, name)){
            @Override
            public boolean exists(){
                return false;
            }
        };
    }

    @Override
    public String name(){
        return file.getName();
    }

    @Override
    public String path(){
        return path;
    }

    private static boolean isChild(ZipFi file, ZipFi dir){
        return dir != file
            && file.path().startsWith(dir.path())
            && (file.path().substring(1 + dir.path().length()).indexOf('/') == -1 || //do not allow extra slashes in the path
            (file.path().endsWith("/") && countSlashes(file.path().substring(1 + dir.path().length())) == 1));
    }

    @Override
    public Fi parent(){
        //root
        if(path.length() == 0) return null;

        if(parent == null){
            parent = allDirectories.find(other -> isChild(this, other));
        }

        return parent;
    }

    @Override
    public Fi[] list(){
        if(children == null){
            children = allFiles.select(f -> f.parent == this || isChild(f, this)).toArray(ZipFi.class);
        }

        return children;
    }

    @Override
    public boolean isDirectory(){
        return entryName == null;
    }

    @Override
    public InputStream read(){
        if(entryName == null) throw new RuntimeException("Not permitted.");
        byte[] bytes = data.files.get(path);
        if(bytes == null) throw new RuntimeException("Entry not found in archive: " + path);
        return new ByteArrayInputStream(bytes);
    }

    @Override
    public long length(){
        if(isDirectory()) return 0;
        byte[] bytes = data.files.get(path);
        return bytes == null ? 0 : bytes.length;
    }

    @Override
    public String toString(){
        return path();
    }
}