package liquibase.resource;

import liquibase.Scope;

import java.lang.ClassLoader;

import java.io.File;
import java.io.FileNotFoundException;
import java.nio.file.*;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class ZipResourceAccessor extends AbstractPathResourceAccessor {

    private FileSystem fileSystem;

    /**
     * The filesystems this accessor opened, outermost first. {@link #close()} closes them.
     */
    private final List<FileSystem> openedFileSystems = new ArrayList<>();

    /**
     * Creates a FileSystemResourceAccessor with the given directories/files as the roots.
     */
    public ZipResourceAccessor(File file) throws FileNotFoundException {
        this(file.toPath());
    }

    public ZipResourceAccessor(Path file) throws FileNotFoundException {
        this(file, new String[0]);
    }

    protected ZipResourceAccessor(Path file, String[] embeddedPaths) throws FileNotFoundException {
        if (file == null) {
            throw new IllegalArgumentException("File must not be null");
        }
        Scope.getCurrentScope().getLog(getClass()).fine("Creating resourceAccessor for file " + file);
        if (!Files.exists(file)) {
            throw new FileNotFoundException("Non-existent file: " + file.toAbsolutePath());
        }
        if (!Files.isRegularFile(file)) {
            throw new IllegalArgumentException("Not a regular file: " + file.toAbsolutePath());
        }
        String lowerCaseName = file.toString().toLowerCase();
        if (!(lowerCaseName.endsWith(".jar") || lowerCaseName.endsWith(".zip"))) {
            throw new IllegalArgumentException("Not a jar or zip file: " + file.toAbsolutePath());
        }

        try {
            // Unlike FileSystems.newFileSystem(URI, ...), the Path overload doesn't register the filesystem with the zip
            // provider, which would keep it and its index of every entry in the archive reachable until someone closed it.
            // Nothing else can find this one, so close() can close it.
            this.fileSystem = FileSystems.newFileSystem(file, Scope.getCurrentScope().getClassLoader());
            openedFileSystems.add(this.fileSystem);

            for (String embeddedPath : embeddedPaths) {
                Path innerPath = fileSystem.getPath(embeddedPath);
                try {
                    this.fileSystem = FileSystems.newFileSystem(innerPath, (ClassLoader) null);
                } catch (FileSystemNotFoundException e) {
                    this.fileSystem = FileSystems.newFileSystem(innerPath, Scope.getCurrentScope().getClassLoader());
                }
                openedFileSystems.add(this.fileSystem);
            }
        } catch (Throwable e) {
            closeFileSystems();
            throw new IllegalArgumentException(e.getMessage(), e);
        }
    }

    /**
     * Closes the filesystems this accessor opened. Resources found through it can't be read afterwards.
     */
    @Override
    public void close() throws Exception {
        closeFileSystems();
    }

    private void closeFileSystems() {
        for (int i = openedFileSystems.size() - 1; i >= 0; i--) {
            try {
                openedFileSystems.get(i).close();
            } catch (Exception e) {
                Scope.getCurrentScope().getLog(getClass()).fine("Error closing " + openedFileSystems.get(i) + ": " + e.getMessage(), e);
            }
        }
        openedFileSystems.clear();
    }

    @Override
    protected Path getRootPath() {
        return this.fileSystem.getPath("/");
    }

    @Override
    protected Resource createResource(Path file, String pathToAdd) {
        return new PathResource(pathToAdd, file);
    }

    @Override
    public List<String> describeLocations() {
        return Collections.singletonList(fileSystem.toString());
    }

    @Override
    public String toString() {
        return getClass().getName() + " (" + getRootPath() + ") (" + fileSystem.toString() + ")";
    }
}
