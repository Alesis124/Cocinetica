-- Ejecútalo UNA vez. Recalcula la media de estrellas de todas las recetas a partir de las
-- valoraciones que ya existen (corrige las que se quedaron en 0 por el fallo de los comentarios).
UPDATE Recetas r
SET r.valoracion = COALESCE(
    (SELECT AVG(v.valoracion) FROM Valoraciones v WHERE v.id_receta = r.id_receta),
    0
);
