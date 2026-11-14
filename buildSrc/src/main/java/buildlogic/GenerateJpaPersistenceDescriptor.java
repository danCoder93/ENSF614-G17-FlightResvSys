package buildlogic;

import java.io.IOException;
import java.lang.annotation.Annotation;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;

import org.gradle.api.DefaultTask;
import org.gradle.api.GradleException;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.tasks.CacheableTask;
import org.gradle.api.tasks.Classpath;
import org.gradle.api.tasks.InputDirectory;
import org.gradle.api.tasks.InputFile;
import org.gradle.api.tasks.OutputFile;
import org.gradle.api.tasks.PathSensitive;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.api.tasks.TaskAction;

@CacheableTask
public abstract class GenerateJpaPersistenceDescriptor extends DefaultTask {
    private static final String MANAGED_CLASSES_MARKER = "        <!-- GENERATED JPA MANAGED CLASSES -->";
    private static final Set<String> MANAGED_ANNOTATIONS = Set.of(
            "jakarta.persistence.Entity",
            "jakarta.persistence.Embeddable",
            "jakarta.persistence.MappedSuperclass",
            "jakarta.persistence.Converter");

    @InputDirectory
    @PathSensitive(PathSensitivity.RELATIVE)
    public abstract DirectoryProperty getClassesDirectory();

    @Classpath
    public abstract ConfigurableFileCollection getAnnotationClasspath();

    @InputFile
    @PathSensitive(PathSensitivity.NONE)
    public abstract RegularFileProperty getDescriptorTemplate();

    @OutputFile
    public abstract RegularFileProperty getGeneratedDescriptor();

    @TaskAction
    public void generateDescriptor() throws IOException {
        Path classesDirectory = getClassesDirectory().get().getAsFile().toPath();
        List<URL> classpathUrls = new ArrayList<>();
        classpathUrls.add(classesDirectory.toUri().toURL());
        for (var file : getAnnotationClasspath().getFiles()) {
            classpathUrls.add(file.toURI().toURL());
        }

        List<String> managedClassNames = findManagedClasses(classesDirectory, classpathUrls);
        Path templatePath = getDescriptorTemplate().get().getAsFile().toPath();
        String template = Files.readString(templatePath, StandardCharsets.UTF_8)
                .replace("\r\n", "\n")
                .replace("\r", "\n");
        if (!template.contains(MANAGED_CLASSES_MARKER)) {
            throw new GradleException("JPA descriptor template must contain " + MANAGED_CLASSES_MARKER);
        }

        String classEntries = managedClassNames.stream()
                .map(name -> "        <class>" + name + "</class>")
                .reduce((left, right) -> left + "\n" + right)
                .orElse("");
        String generatedXml = template.replace(MANAGED_CLASSES_MARKER, classEntries);
        Path outputPath = getGeneratedDescriptor().get().getAsFile().toPath();
        Files.createDirectories(outputPath.getParent());
        Files.writeString(outputPath, generatedXml, StandardCharsets.UTF_8);
    }

    private List<String> findManagedClasses(Path classesDirectory, List<URL> classpathUrls) throws IOException {
        TreeSet<String> managedClasses = new TreeSet<>();

        try (URLClassLoader classLoader = new URLClassLoader(
                classpathUrls.toArray(URL[]::new), ClassLoader.getPlatformClassLoader());
                Stream<Path> classFiles = Files.walk(classesDirectory)) {
            for (Path classFile : classFiles.filter(path -> path.toString().endsWith(".class")).toList()) {
                String relativeName = classesDirectory.relativize(classFile).toString();
                String className = relativeName.substring(0, relativeName.length() - ".class".length())
                        .replace(classFile.getFileSystem().getSeparator(), ".");
                if (className.equals("module-info") || className.endsWith(".package-info")) {
                    continue;
                }

                try {
                    Class<?> type = classLoader.loadClass(className);
                    for (Annotation annotation : type.getDeclaredAnnotations()) {
                        if (MANAGED_ANNOTATIONS.contains(annotation.annotationType().getName())) {
                            managedClasses.add(className);
                            break;
                        }
                    }
                } catch (LinkageError | ClassNotFoundException exception) {
                    throw new GradleException("Unable to inspect compiled application class " + className, exception);
                }
            }
        }

        return List.copyOf(managedClasses);
    }
}
