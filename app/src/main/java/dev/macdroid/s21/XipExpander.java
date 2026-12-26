// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (c) 2026 Tarek Wasfy
package dev.idroid.panel;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import android.system.Os;
import java.util.*;
import org.tukaani.xz.SingleXZInputStream;

/** Expands an existing XIP locally when the guest's xip secure container is unavailable. */
final class XipExpander {
    private static volatile boolean busy;
    private static File installedPath(File base,String name) throws Exception {
        int pos=name.indexOf("Xcode.app/");
        if (pos<0) return null;
        base=base.getCanonicalFile();
        File file=new File(base,name.substring(pos+"Xcode.app/".length())).getCanonicalFile();
        if (!file.toPath().startsWith(base.toPath())) throw new IOException("Unsafe Xcode path");
        return file;
    }

    /** Restore sorted-CPIO canaries using the actual carrier of each inode/size. */
    static synchronized String repairInstalled(BuildEngine engine) throws Exception {
        File imports=new File(engine.root,"private/var/tmp/macdroid/imports");
        File[] archives=imports.listFiles((dir,name) -> name.matches("[a-f0-9]{32}\\.xip"));
        if (archives==null || archives.length==0) throw new IOException("No XIP found");
        Arrays.sort(archives,Comparator.comparingLong(File::lastModified).reversed());
        File stage=new File(imports,"repair-"+UUID.randomUUID().toString().replace("-",""));
        Files.createDirectory(stage.toPath());
        File scratch=Files.createTempDirectory(engine.files.toPath(),"xip-repair-").toFile();
        try {
            String guestStage="/private/var/tmp/macdroid/imports/"+stage.getName();
            Process xar=launch(engine,scratch,new File(stage,"xar.log"),"/usr/bin/xar","-xf",
                    "/private/var/tmp/macdroid/imports/"+archives[0].getName(),"-C",guestStage,"Content");
            if (xar.waitFor()!=0) throw new IOException("XAR extraction failed");
            File content=new File(stage,"Content");
            return restore(new File(engine.root,"Applications/Xcode.app"),content);
        } finally {
            try { engine.remove(stage); } catch (IOException ignored) { }
            try { engine.remove(scratch); } catch (IOException ignored) { }
        }
    }

    private static String restore(File base,File content) throws Exception {
            Map<String,List<String>> needed=new HashMap<>();
            try (InputStream input=new PbxzInput(new BufferedInputStream(new FileInputStream(content),65536))) {
                CpioExtractor.scan(input,(name,ino,size,canary) -> {
                    if (canary && name.contains("Xcode.app/"))
                        needed.computeIfAbsent(ino+":"+size,k -> new ArrayList<>()).add(name);
                });
            }
            int[] repaired={0};
            try (InputStream input=new PbxzInput(new BufferedInputStream(new FileInputStream(content),65536))) {
                CpioExtractor.scan(input,(name,ino,size,canary) -> {
                    String key=ino+":"+size;
                    if (canary || !needed.containsKey(key)) return;
                    File carrier=installedPath(base,name);
                    if (carrier==null || !carrier.isFile() || carrier.length()!=size) return;
                    for (String destination:needed.get(key)) {
                        File target=installedPath(base,destination);
                        if (target==null || target.equals(carrier) || !target.isFile()) continue;
                        File temp=new File(target.getParentFile(),".macdroid-link-"+UUID.randomUUID().toString());
                        String parent=target.getParent();
                        int parentMode=Os.stat(parent).st_mode & 0777;
                        try {
                            // Xcode seals many directories read-only. Restore their
                            // original permissions immediately after replacing a canary.
                            if ((parentMode & 0200)==0) Os.chmod(parent,parentMode|0200);
                            // Android app storage may deny hard links even within
                            // the same directory. Replacing the same-sized canary
                            // with a copy keeps steady-state storage comparable.
                            try { Os.link(carrier.getAbsolutePath(),temp.getAbsolutePath()); }
                            catch (android.system.ErrnoException denied) {
                                int mode=Os.stat(target.getAbsolutePath()).st_mode & 0777;
                                Files.copy(carrier.toPath(),temp.toPath());
                                Os.chmod(temp.getAbsolutePath(),mode);
                            }
                            Files.move(temp.toPath(),target.toPath(),StandardCopyOption.REPLACE_EXISTING,
                                    StandardCopyOption.ATOMIC_MOVE);
                            repaired[0]++;
                        } finally {
                            temp.delete();
                            if ((parentMode & 0200)==0) Os.chmod(parent,parentMode);
                        }
                    }
                    needed.remove(key);
                });
            }
            int unresolved=0;
            for (List<String> group:needed.values()) unresolved+=group.size();
            return "repaired="+repaired[0]+" unresolved="+unresolved;
    }
    static synchronized String expand(BuildEngine engine) throws Exception {
        return expand(engine,null);
    }

    static synchronized String expand(BuildEngine engine,File selected) throws Exception {
        if (busy) throw new IOException("An XIP expansion is already running");
        busy=true;
        try {
            File imports=new File(engine.root,"private/var/tmp/macdroid/imports");
            File[] files=imports.listFiles((dir,name) -> name.matches("[a-f0-9]{32}\\.xip"));
            if (files==null || files.length==0) throw new IOException("No downloaded XIP was found");
            Arrays.sort(files,Comparator.comparingLong(File::lastModified).reversed());
            File archive=selected==null ? files[0] : selected;
            if (new File(engine.root,"Applications/Xcode.app").exists())
                throw new IOException("Xcode.app already exists; preserve or move it first");
            String name="manual-"+UUID.randomUUID().toString().replace("-","");
            File stage=new File(imports,name);
            Files.createDirectory(stage.toPath());
            String guestStage="/private/var/tmp/macdroid/imports/"+name;
            String guestArchive="/private/var/tmp/macdroid/imports/"+archive.getName();
            File scratch=Files.createTempDirectory(engine.files.toPath(),"xip-loader-").toFile();
            try {
                Process xar=launch(engine,scratch,new File(stage,"xar.log"),"/usr/bin/xar",
                        "-xf",guestArchive,"-C",guestStage,"Content");
                if (xar.waitFor()!=0) throw new IOException("XAR extraction failed");
                File content=new File(stage,"Content");
                if (!content.isFile()) throw new IOException("XIP Content is missing");
                try (InputStream input=new PbxzInput(new BufferedInputStream(new FileInputStream(content),65536))) {
                    CpioExtractor.extract(input,stage);
                }
                if (!new File(stage,"Xcode.app/Contents/Developer/usr/bin/xcodebuild").isFile())
                    throw new IOException("Xcode payload extraction failed");
                Files.delete(content.toPath());
                return finalizeStage(engine,name.substring("manual-".length()));
            } finally { try { engine.remove(scratch); } catch (IOException ignored) { } }
        } finally { busy=false; }
    }

    static String installArchive(BuildEngine engine,File archive,String id) throws Exception {
        File parent=archive.getParentFile();
        File stage=Files.createTempDirectory(parent.toPath(),id+"-native-").toFile();
        File scratch=Files.createTempDirectory(engine.files.toPath(),"xip-native-").toFile();
        File log=new File(scratch,"expand.log");
        String imports="/private/var/tmp/macdroid/imports/";
        boolean installed=false;
        try {
            Process nativeXip=launch(engine,scratch,log,"/bin/sh","-c",
                    "cd \"$1\" && exec /usr/bin/xip --expand \"$2\"","macdroid-xip",
                    imports+stage.getName(),imports+archive.getName());
            if (nativeXip.waitFor()==0) {
                if (!new File(stage,"Xcode.app/Contents/Developer/usr/bin/xcodebuild").isFile())
                    throw new IOException("Apple XIP expansion did not produce Xcode.app");
                Files.move(new File(stage,"Xcode.app").toPath(),new File(engine.root,"Applications/Xcode.app").toPath());
                installed=true;
            } else {
                String message=new String(Files.readAllBytes(log.toPath()),StandardCharsets.UTF_8);
                if (!message.toLowerCase(Locale.ROOT).contains("secure container"))
                    throw new IOException("Apple XIP expansion failed: "+message.trim());
            }
        } finally {
            try { engine.remove(stage); } catch (IOException ignored) { }
            try { engine.remove(scratch); } catch (IOException ignored) { }
        }
        return installed ? engine.terminalStart(BuildEngine.xcodeFirstLaunchCommand()) : expand(engine,archive);
    }

    static String finalizeStage(BuildEngine engine,String id) throws Exception {
        if (id==null || !id.matches("[a-f0-9]{32}")) throw new IOException("Invalid extraction ID");
        String app="/private/var/tmp/macdroid/imports/manual-"+id+"/Xcode.app";
        File physical=new File(engine.root,"private/var/tmp/macdroid/imports/manual-"+id+"/Xcode.app");
        if (!new File(physical,"Contents/Developer/usr/bin/xcodebuild").isFile())
            throw new IOException("Extracted Xcode is incomplete");
        // Verify the bundle's code signatures and sealed resources in the guest.
        return engine.terminalStart("/bin/stty -echo; /usr/bin/codesign --verify --deep --strict -R='anchor apple' '"+app+
                "' && test ! -e /Applications/Xcode.app && /bin/mv '"+app+"' /Applications/Xcode.app && "+
                "(" + BuildEngine.xcodeFirstLaunchCommand() + ")");
    }

    private static Process launch(BuildEngine engine,File scratch,File log,String... args) throws IOException {
        List<String> command=new ArrayList<>(Arrays.asList(engine.loader.getAbsolutePath(),"--root",
                engine.root.getAbsolutePath(),"--scratch",scratch.getAbsolutePath(),"--panel-port","0"));
        command.addAll(Arrays.asList(args));
        return new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(log).start();
    }

    private static final class Limited extends InputStream {
        private final InputStream input;
        long remaining;
        Limited(InputStream input,long size) { this.input=input; remaining=size; }
        @Override public int read() throws IOException {
            if (remaining==0) return -1;
            int value=input.read();
            if (value<0) throw new EOFException();
            remaining--;
            return value;
        }
        @Override public int read(byte[] b,int off,int len) throws IOException {
            if (remaining==0) return -1;
            int count=input.read(b,off,(int)Math.min(len,remaining));
            if (count<0) throw new EOFException();
            remaining-=count;
            return count;
        }
    }

    private static final class PbxzInput extends InputStream {
        private final DataInputStream input;
        private long flags;
        private Limited chunk;
        private InputStream decoded;
        private final byte[] one=new byte[1];
        PbxzInput(InputStream source) throws IOException {
            input=new DataInputStream(source);
            if (input.readInt()!=0x70627a78) throw new IOException("Unsupported XIP payload");
            flags=input.readLong();
        }
        @Override public int read() throws IOException {
            int n=read(one,0,1); return n<0 ? -1 : one[0]&255;
        }
        @Override public int read(byte[] b,int off,int len) throws IOException {
            if (len==0) return 0;
            while (true) {
                if (decoded!=null) {
                    int n=decoded.read(b,off,len);
                    if (n>=0) return n;
                    if (chunk.remaining!=0) throw new IOException("Incomplete PBZX chunk");
                    decoded=null;
                }
                if ((flags & (1L<<24))==0) return -1;
                flags=input.readLong();
                long size=input.readLong();
                if (size<1 || size>(1L<<24)) throw new IOException("Invalid PBZX chunk size");
                chunk=new Limited(input,size);
                decoded=size==(1L<<24) ? chunk : new SingleXZInputStream(chunk,131072);
            }
        }
        @Override public void close() throws IOException { input.close(); }
    }
}
