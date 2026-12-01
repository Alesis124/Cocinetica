-- Ejecuta ESTO PRIMERO (en phpMyAdmin o con el cliente de MariaDB), sobre la base de datos Cocinetica.
-- Después sube los 3 archivos PHP de esta carpeta y, por último, instala la app.

-- Etiquetas dietéticas (texto separado por comas, p. ej. "vegano,sin_gluten")
ALTER TABLE Recetas ADD COLUMN etiquetas VARCHAR(255) NOT NULL DEFAULT '';

-- Fecha de subida. Las recetas que ya existen quedan en NULL (se tratan como "antiguas");
-- las nuevas se rellenan solas con la fecha y hora actuales.
ALTER TABLE Recetas ADD COLUMN fecha_creacion DATETIME NULL DEFAULT NULL;
ALTER TABLE Recetas MODIFY COLUMN fecha_creacion DATETIME NULL DEFAULT CURRENT_TIMESTAMP;
