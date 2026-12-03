-- Consulta paginada del operario sin depender de la proyección de notificaciones.
CREATE INDEX idx_corrective_actions_assignee_page
    ON corrective_actions (company_id, site_id, assignee_id, id DESC);
