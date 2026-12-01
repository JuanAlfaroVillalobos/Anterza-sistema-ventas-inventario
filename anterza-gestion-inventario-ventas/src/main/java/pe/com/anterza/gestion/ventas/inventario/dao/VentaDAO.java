package pe.com.anterza.gestion.ventas.inventario.dao;

import org.springframework.data.jpa.repository.JpaRepository;

import pe.com.anterza.gestion.ventas.inventario.modelo.Venta;

public interface VentaDAO extends JpaRepository<Venta, Integer> {

}