package pe.edu.utp.huertohostel.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

/**
 * Datos del hotel que salen impresos en el comprobante de estadia. Es una fila unica
 * (id_configuracion = 1): no hay varios hoteles, hay uno y sus datos cambian.
 */
@Entity
@Table(name = "configuracion_hotel")
public class ConfiguracionHotel {

    @Id
    @Column(name = "id_configuracion")
    private Short idConfiguracion = 1;

    @Column(name = "nombre")
    private String nombre;

    @Column(name = "ruc")
    private String ruc;

    @Column(name = "direccion")
    private String direccion;

    @Column(name = "telefono")
    private String telefono;

    @Column(name = "correo")
    private String correo;

    @Column(name = "mensaje_pie")
    private String mensajePie;

    @Column(name = "fecha_actualizacion")
    private LocalDateTime fechaActualizacion;

    public ConfiguracionHotel() {}

    public Short getIdConfiguracion() { return idConfiguracion; }
    public void setIdConfiguracion(Short idConfiguracion) { this.idConfiguracion = idConfiguracion; }

    public String getNombre() { return nombre; }
    public void setNombre(String nombre) { this.nombre = nombre; }

    public String getRuc() { return ruc; }
    public void setRuc(String ruc) { this.ruc = ruc; }

    public String getDireccion() { return direccion; }
    public void setDireccion(String direccion) { this.direccion = direccion; }

    public String getTelefono() { return telefono; }
    public void setTelefono(String telefono) { this.telefono = telefono; }

    public String getCorreo() { return correo; }
    public void setCorreo(String correo) { this.correo = correo; }

    public String getMensajePie() { return mensajePie; }
    public void setMensajePie(String mensajePie) { this.mensajePie = mensajePie; }

    public LocalDateTime getFechaActualizacion() { return fechaActualizacion; }
    public void setFechaActualizacion(LocalDateTime fechaActualizacion) { this.fechaActualizacion = fechaActualizacion; }
}
