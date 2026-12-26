// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (c) 2026 Tarek Wasfy
package dev.idroid.panel;

import android.system.Os;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** Extracts a CPIO stream while postponing links and directory permissions. */
final class CpioExtractor {
    private static final byte[] CANARY="NULLcanary".getBytes(StandardCharsets.US_ASCII);

    private static boolean isCanary(byte[] head,int length) {
        if (length<CANARY.length) return false;
        for (int i=0;i<length;i++) {
            if (head[i]!=(i<CANARY.length ? CANARY[i] : 0)) return false;
        }
        return true;
    }

    interface Visitor { void visit(String name,long ino,long size,boolean canary) throws Exception; }

    /** Scan Xcode's sorted CPIO. Some entries contain a NULLcanary in place of
     * the bytes stored in another entry with the same inode and size. */
    static void scan(InputStream source,Visitor visitor) throws Exception {
        DataInputStream in=new DataInputStream(new BufferedInputStream(source,65536));
        while (true) {
            String magic=ascii(in,6);
            long mode,size,namesize,ino;
            boolean aligned;
            if (magic.equals("070701") || magic.equals("070702")) {
                long[] f=new long[13];
                for (int i=0;i<f.length;i++) f[i]=number(ascii(in,8),16);
                ino=f[0]; mode=f[1]; size=f[6]; namesize=f[11]; aligned=true;
            } else if (magic.equals("070707")) {
                ascii(in,6); ino=number(ascii(in,6),8); mode=number(ascii(in,6),8);
                ascii(in,6); ascii(in,6); ascii(in,6); ascii(in,6); ascii(in,11);
                namesize=number(ascii(in,6),8); size=number(ascii(in,11),8); aligned=false;
            } else throw new IOException("Unsupported CPIO format");
            if (namesize<1 || namesize>4096 || size<0 || size>64L*1024*1024*1024)
                throw new IOException("Invalid CPIO entry");
            byte[] name=new byte[(int)namesize]; in.readFully(name);
            if (name[name.length-1]!=0) throw new IOException("Invalid CPIO name");
            String path=new String(name,0,name.length-1,StandardCharsets.UTF_8);
            if (aligned) skip(in,(4-((110+namesize)&3))&3);
            if (path.equals("TRAILER!!!")) return;
            if ((mode & 0170000)==0100000 && size>0) {
                byte[] head=new byte[(int)Math.min(size,64)]; in.readFully(head);
                visitor.visit(path,ino,size,isCanary(head,head.length));
                skip(in,size-head.length);
            } else skip(in,size);
            if (aligned) skip(in,(4-(size&3))&3);
        }
    }
    private static final class Entry {
        final File file; final int mode; final String target;
        Entry(File file,int mode,String target) { this.file=file; this.mode=mode; this.target=target; }
    }

    static void extract(InputStream source,File root) throws Exception {
        DataInputStream in=new DataInputStream(new BufferedInputStream(source,65536));
        Path base=root.toPath().toAbsolutePath().normalize();
        List<Entry> dirs=new ArrayList<>(), symlinks=new ArrayList<>();
        Map<String,File> hardSources=new HashMap<>();
        Map<String,List<Entry>> hardPending=new HashMap<>();
        Map<String,File> carriers=new HashMap<>();
        Map<String,List<Entry>> placeholders=new HashMap<>();
        byte[] buffer=new byte[65536];
        byte[] head=new byte[64];
        long total=0;
        while (true) {
            String magic=ascii(in,6);
            long mode, size, namesize, ino, links;
            String device;
            boolean aligned;
            if (magic.equals("070701") || magic.equals("070702")) {
                long[] f=new long[13];
                for (int i=0;i<f.length;i++) f[i]=number(ascii(in,8),16);
                ino=f[0]; mode=f[1]; links=f[4]; size=f[6]; namesize=f[11];
                device=f[7]+":"+f[8]; aligned=true;
            } else if (magic.equals("070707")) {
                device=ascii(in,6); ino=number(ascii(in,6),8); mode=number(ascii(in,6),8);
                ascii(in,6); ascii(in,6); links=number(ascii(in,6),8); ascii(in,6);
                ascii(in,11); namesize=number(ascii(in,6),8); size=number(ascii(in,11),8);
                aligned=false;
            } else throw new IOException("Unsupported CPIO format");
            if (namesize<1 || namesize>4096 || size<0 || size>64L*1024*1024*1024)
                throw new IOException("Invalid CPIO entry");
            byte[] nameBytes=new byte[(int)namesize]; in.readFully(nameBytes);
            if (nameBytes[nameBytes.length-1]!=0) throw new IOException("Invalid CPIO name");
            String name=new String(nameBytes,0,nameBytes.length-1,StandardCharsets.UTF_8);
            if (aligned) skip(in,(4-((110+namesize)&3))&3);
            if (name.equals("TRAILER!!!")) break;
            Path path=base.resolve(name).normalize();
            if (name.startsWith("/") || !path.startsWith(base)) throw new IOException("Unsafe CPIO path");
            if (path.equals(base)) { skip(in,size); if (aligned) skip(in,(4-(size&3))&3); continue; }
            File file=path.toFile();
            File parent=file.getParentFile();
            if (!parent.isDirectory() && !parent.mkdirs()) throw new IOException("Cannot create "+parent);
            int kind=(int)mode & 0170000;
            if (kind==0040000) {
                if (!file.isDirectory() && !file.mkdir()) throw new IOException("Cannot create "+file);
                dirs.add(new Entry(file,(int)mode,null));
                skip(in,size);
            } else if (kind==0120000) {
                if (size>4096) throw new IOException("Invalid symlink");
                byte[] target=new byte[(int)size]; in.readFully(target);
                symlinks.add(new Entry(file,(int)mode,new String(target,StandardCharsets.UTF_8)));
            } else if (kind==0100000) {
                String key=device+":"+ino;
                if (links>1 && size==0) {
                    hardPending.computeIfAbsent(key,k -> new ArrayList<>()).add(new Entry(file,(int)mode,null));
                } else {
                    if (file.exists() || !file.createNewFile()) throw new IOException("Duplicate CPIO file");
                    int prefix=(int)Math.min(size,head.length);
                    in.readFully(head,0,prefix);
                    String payloadKey=ino+":"+size;
                    if (isCanary(head,prefix)) {
                        placeholders.computeIfAbsent(payloadKey,k -> new ArrayList<>())
                                .add(new Entry(file,(int)mode,null));
                        skip(in,size-prefix);
                    } else {
                        try (OutputStream out=new BufferedOutputStream(new FileOutputStream(file),65536)) {
                            out.write(head,0,prefix);
                            long left=size-prefix;
                            while (left>0) {
                                int n=in.read(buffer,0,(int)Math.min(buffer.length,left));
                                if (n<0) throw new EOFException();
                                out.write(buffer,0,n); left-=n;
                            }
                        }
                        Os.chmod(file.getAbsolutePath(),(int)mode & 0777);
                        if (links>1) hardSources.put(key,file);
                        if (size>0) carriers.putIfAbsent(payloadKey,file);
                    }
                    total+=size;
                    if (total>64L*1024*1024*1024) throw new IOException("CPIO exceeds size limit");
                }
            } else throw new IOException("Unsupported CPIO entry type");
            if (aligned) skip(in,(4-(size&3))&3);
        }
        for (Map.Entry<String,List<Entry>> group:placeholders.entrySet()) {
            File sourceFile=carriers.get(group.getKey());
            if (sourceFile==null) throw new IOException("Missing data for XIP CPIO entry");
            for (Entry entry:group.getValue()) {
                Files.copy(sourceFile.toPath(),entry.file.toPath(),StandardCopyOption.REPLACE_EXISTING);
                Os.chmod(entry.file.getAbsolutePath(),entry.mode & 0777);
            }
        }
        for (Map.Entry<String,List<Entry>> group:hardPending.entrySet()) {
            File original=hardSources.get(group.getKey());
            for (Entry entry:group.getValue()) {
                if (original==null) {
                    if (!entry.file.createNewFile()) throw new IOException("Duplicate hard link");
                    Os.chmod(entry.file.getAbsolutePath(),entry.mode & 0777);
                    original=entry.file;
                } else Os.link(original.getAbsolutePath(),entry.file.getAbsolutePath());
            }
        }
        for (Entry entry:symlinks) Os.symlink(entry.target,entry.file.getAbsolutePath());
        dirs.sort((a,b) -> Integer.compare(b.file.getPath().length(),a.file.getPath().length()));
        for (Entry entry:dirs) Os.chmod(entry.file.getAbsolutePath(),entry.mode & 0777);
    }

    private static String ascii(DataInputStream in,int length) throws IOException {
        byte[] bytes=new byte[length]; in.readFully(bytes); return new String(bytes,StandardCharsets.US_ASCII);
    }
    private static long number(String text,int radix) throws IOException {
        try { return Long.parseLong(text,radix); }
        catch (NumberFormatException e) { throw new IOException("Invalid CPIO number",e); }
    }
    private static void skip(DataInputStream in,long count) throws IOException {
        while (count>0) {
            int n=in.skipBytes((int)Math.min(count,65536));
            if (n==0) { in.readByte(); n=1; }
            count-=n;
        }
    }
}
