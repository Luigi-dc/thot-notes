package com.thot.android;

import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.UriPermission;
import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;

/**
 * Vault folders chosen with the system picker (SAF), for the native side
 * (saf-bridge.c): Thot's own Java code runs in GraalVM and reaches these
 * methods only through JNI.
 */
public final class ThotSaf {
    private ThotSaf() {}

    private static final String[] COLUMNS = {
            Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE,
            Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED};

    /** Keeps access to the folder across restarts. */
    public static void persist(Context context, String treeUri) {
        context.getContentResolver().takePersistableUriPermission(Uri.parse(treeUri),
                Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
    }

    public static boolean hasPermission(Context context, String treeUri) {
        Uri tree = Uri.parse(treeUri);
        for (UriPermission p : context.getContentResolver().getPersistedUriPermissions()) {
            if (p.getUri().equals(tree) && p.isReadPermission() && p.isWritePermission()) return true;
        }
        return false;
    }

    public static String rootId(String treeUri) {
        return DocumentsContract.getTreeDocumentId(Uri.parse(treeUri));
    }

    /**
     * Every entry under {@code parentId} (all levels when {@code recursive}), one line each:
     * path \t dir(0/1) \t size \t mtime \t documentId; in names \ is \\, tab is \t, newline is \n.
     */
    public static String list(Context context, String treeUri, String parentId, String prefix, boolean recursive)
            throws java.io.FileNotFoundException {
        Uri tree = Uri.parse(treeUri);
        StringBuilder out = new StringBuilder();
        list(context.getContentResolver(), tree, parentId, prefix, recursive, out);
        return out.toString();
    }

    private static void list(ContentResolver resolver, Uri tree, String parentId, String prefix,
                             boolean recursive, StringBuilder out) throws java.io.FileNotFoundException {
        Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parentId);
        try (Cursor cursor = resolver.query(children, COLUMNS, null, null, null)) {
            // A folder that is gone is not an empty folder: the sync would delete everything.
            if (cursor == null) throw new java.io.FileNotFoundException(parentId);
            while (cursor.moveToNext()) {
                String id = cursor.getString(0);
                String path = prefix + escape(cursor.getString(1));
                boolean dir = Document.MIME_TYPE_DIR.equals(cursor.getString(2));
                out.append(path).append('\t').append(dir ? 1 : 0).append('\t')
                        .append(cursor.isNull(3) ? 0 : cursor.getLong(3)).append('\t')
                        .append(cursor.isNull(4) ? 0 : cursor.getLong(4)).append('\t').append(id).append('\n');
                if (dir && recursive) list(resolver, tree, id, path + "/", true, out);
            }
        }
    }

    /** One document: dir(0/1) \t size \t mtime, or "" when it no longer exists. */
    public static String stat(Context context, String treeUri, String documentId) {
        try (Cursor cursor = context.getContentResolver().query(document(treeUri, documentId),
                new String[] {Document.COLUMN_MIME_TYPE, Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED},
                null, null, null)) {
            if (cursor == null || !cursor.moveToFirst()) return "";
            boolean dir = Document.MIME_TYPE_DIR.equals(cursor.getString(0));
            return (dir ? 1 : 0) + "\t" + (cursor.isNull(1) ? 0 : cursor.getLong(1)) + "\t"
                    + (cursor.isNull(2) ? 0 : cursor.getLong(2));
        } catch (RuntimeException gone) {
            return ""; // the provider throws for a document that no longer exists
        }
    }

    private static String escape(String name) {
        return name.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n");
    }

    private static Uri document(String treeUri, String documentId) {
        return DocumentsContract.buildDocumentUriUsingTree(Uri.parse(treeUri), documentId);
    }

    /** A descriptor the caller owns: mode "r" or "rwt". */
    public static int openFd(Context context, String treeUri, String documentId, String mode) throws Exception {
        ParcelFileDescriptor pfd = context.getContentResolver().openFileDescriptor(document(treeUri, documentId), mode);
        if (pfd == null) throw new java.io.FileNotFoundException(documentId);
        return pfd.detachFd();
    }

    /** Creates a file or folder and returns its id; octet-stream keeps the name exactly as given. */
    public static String create(Context context, String treeUri, String parentId, String name, boolean dir) throws Exception {
        Uri created = DocumentsContract.createDocument(context.getContentResolver(), document(treeUri, parentId),
                dir ? Document.MIME_TYPE_DIR : "application/octet-stream", name);
        if (created == null) throw new java.io.IOException("Cannot create " + name);
        return DocumentsContract.getDocumentId(created);
    }

    public static String rename(Context context, String treeUri, String documentId, String name) throws Exception {
        Uri renamed = DocumentsContract.renameDocument(context.getContentResolver(), document(treeUri, documentId), name);
        return renamed == null ? documentId : DocumentsContract.getDocumentId(renamed);
    }

    public static String move(Context context, String treeUri, String documentId, String fromParentId, String toParentId)
            throws Exception {
        Uri moved = DocumentsContract.moveDocument(context.getContentResolver(), document(treeUri, documentId),
                document(treeUri, fromParentId), document(treeUri, toParentId));
        if (moved == null) throw new java.io.IOException("Cannot move " + documentId);
        return DocumentsContract.getDocumentId(moved);
    }

    public static void delete(Context context, String treeUri, String documentId) throws Exception {
        if (!DocumentsContract.deleteDocument(context.getContentResolver(), document(treeUri, documentId))) {
            throw new java.io.IOException("Cannot delete " + documentId);
        }
    }
}
