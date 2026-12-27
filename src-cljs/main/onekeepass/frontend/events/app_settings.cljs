(ns onekeepass.frontend.events.app-settings
  (:require-macros [onekeepass.frontend.okp-macros :refer [as-map]]
                   [onekeepass.frontend.translation :refer [tr-m]])
  (:require [clojure.string :as str]
            [onekeepass.frontend.background :as bg]
            [onekeepass.frontend.events.common :as cmn-events :refer [check-error on-error]]
            [onekeepass.frontend.utils :refer [str->int]]
            [re-frame.core :refer [dispatch reg-event-db reg-event-fx reg-fx
                                   reg-sub subscribe]]))

(def panels [:general-info :security-info :file-management :browser-integration])

(defn field-update-factory
  "Creates a function that can be used as on-change handler for text fields
  The kw-field-name can be a single keyword or a vector of keywords
  depending on where the field value needs to be updated in the app-settings data
  For example, to update the 'theme' field in preference-data map, we need to
  pass [:preference-data :theme] as the kw-field-name argument
  "
  [kw-field-name]
  (fn [^js/Event e]
    (dispatch [:app-settings-field-update kw-field-name (->  e .-target .-value)])))

(defn field-update [kw-field-name value]
  ;; (println "field-update: " kw-field-name value)
  (dispatch [:app-settings-field-update kw-field-name value]))

#_(defn app-settings-dialog-read-start []
    (dispatch [:app-settings/read-start]))

(defn app-settings-dialog-close []
  (dispatch [:app-settings-dialog-close]))

(defn app-settings-panel-select [kw-panel]
  (dispatch [:app-settings-panel-select kw-panel]))

(defn app-settings-save []
  (dispatch [:app-settings-save]))

(defn open-backup-dir-dialog []
  (dispatch [:app-settings/open-backup-dir-dialog]))

(defn app-settings-dialog-data []
  (subscribe [:app-settings-dialog-data]))

(defn browser-manifest-statuses []
  (subscribe [:browser-manifest-statuses]))

(defn browser-reconnect-confirm-dialog-data []
  (subscribe [:browser-reconnect-confirm-dialog-data]))

(defn browser-reconnect-confirm-dialog-show [status]
  (dispatch [:browser-integration/reconnect-confirm-dialog-show status]))

(defn browser-reconnect-confirm-dialog-close []
  (dispatch [:browser-integration/reconnect-confirm-dialog-close]))

(defn browser-reconnect-confirmed []
  (dispatch [:browser-integration/reconnect-confirmed]))

(defn safari-extension-state []
  (subscribe [:app-settings-safari-extension-state]))

(defn safari-open-extension-settings []
  (dispatch [:app-settings-safari-open-extension-settings]))

(defn app-settings-modified []
  (subscribe [:app-settings-modified]))

#_(def field-not-empty? (comp not empty?))

;; Note ks includes :app-settings
(defn- convert-value
  "(->  e .-target .-value) returns a string value 
  and to make comparision with undo-data, we need to make sure both values 
  are 'int' type
  "
  [ks value]
  (cond (or (= ks [:app-settings :preference-data :clipboard-timeout])
            (= ks [:app-settings :preference-data :session-timeout])
            (= ks [:app-settings :preference-data :backup :max-copies]))
        (str->int value)

        :else
        value))

(defn- validate-security-fields
  [app-db]
  (let [{:keys [clipboard-timeout session-timeout]} (get-in app-db [:app-settings :preference-data])
        ;; Need to convert incoming str values to the proper int values 
        errors (cond-> {}
                 (or (nil? session-timeout) (< session-timeout 1)  (> session-timeout 1440))
                 (assoc :session-timeout (tr-m  appSettings "sessionValidVal"))

                 (or (nil? clipboard-timeout) (< clipboard-timeout 10)  (> clipboard-timeout 300) #_(or (< clipboard-timeout 10) (> clipboard-timeout 300)))
                 (assoc :clipboard-timeout (tr-m  appSettings "clipboardValidVal")))]

    errors))

(defn- validate-file-management-fields
  [app-db]
  (let [{:keys [backup]} (get-in app-db [:app-settings :preference-data])
        {:keys [enabled dir max-copies]} backup]
    (cond-> {}
      (and enabled (str/blank? dir))
      (assoc :backup-dir "Backup directory is required when backup is enabled")

      ;; Only validated while backup is enabled - the field is disabled otherwise
      ;; and a stale value should not block saving the rest of the settings
      (and enabled
           (or (nil? max-copies) (< max-copies 1) (> max-copies 100)))
      (assoc :backup-max-copies (tr-m appSettings "backupCopiesValidVal")))))


(defn- validate-required-fields
  [db panel]
  (cond
    (= panel :security-info)
    (validate-security-fields db)

    (= panel :file-management)
    (validate-file-management-fields db)

    :else
    {}))

#_(defn- validate-all-panels [db]
    (reduce (fn [v panel]
              (let [errors (validate-required-fields db panel)]
                (if (boolean (seq errors))
                  ;; early return when the first panel has some errors
                  (reduced [panel errors])
                  v))) [] panels))

(def settings-default-data {:dialog-show false
                            :panel :general-info
                            :api-error-text nil
                            :error-fields nil
                            :backup-dir-user-selected false
                            :undo-data nil
                            :preference-data {}})

(defn- backup-dir-needs-user-grant?
  [db]
  (let [mas-build? (:mas-build db)
        backup (get-in db [:app-settings :preference-data :backup])
        undo-backup (get-in db [:app-settings :undo-data :backup])
        {:keys [enabled dir]} backup
        picked? (get-in db [:app-settings :backup-dir-user-selected])]
    (and mas-build?
         enabled
         (not (str/blank? dir))
         (not picked?)
         (not= dir (:dir undo-backup)))))

#_(defn init-dialog-data [app-db])

(reg-event-fx
 :app-settings/read-start
 (fn [{:keys [db]} [_event-id]]
   (let [pd (:app-preference db)]
     {:db (-> db (assoc-in [:app-settings] settings-default-data)
              (assoc-in  [:app-settings :dialog-show] true)
              (assoc-in [:app-settings :undo-data]
                        (select-keys pd [:theme
                                         :language
                                         :session-timeout
                                         :clipboard-timeout
                                         :window-action-on-copy
                                         :backup
                                         :browser-ext-support
                                         :ssh-agent-support
                                         :auto-save
                                         :default-entry-category-groupings]))
              (assoc-in  [:app-settings :preference-data] pd))
        :fx [[:load-browser-manifest-statuses nil]
             [:app-settings-load-safari-extension-state nil]]})))

(reg-fx
 :load-browser-manifest-statuses
 (fn [_]
   (bg/browser-ext-manifest-statuses
    (fn [api-response]
      (when-let [statuses (check-error api-response)]
        (dispatch [:browser-integration/manifest-statuses-loaded statuses]))))))

;; Whether Safari knows the OneKeePass extension and has it turned on. Read each time
;; the settings dialog opens, since the user changes it in Safari
(reg-fx
 :app-settings-load-safari-extension-state
 (fn [_]
   (bg/safari-extension-state
    (fn [api-response]
      (when-let [state (check-error api-response)]
        (dispatch [:app-settings-safari-extension-state-loaded state]))))))

(reg-event-db
 :app-settings-safari-extension-state-loaded
 (fn [db [_event-id state]]
   (assoc-in db [:app-settings :safari-extension-state] state)))

(reg-event-fx
 :app-settings-safari-open-extension-settings
 (fn [_cofx _event-vec]
   {:fx [[:bg-safari-extension-show-settings nil]]}))

(reg-fx
 :bg-safari-extension-show-settings
 (fn [_]
   (bg/safari-extension-show-settings
    (fn [api-response]
      (on-error api-response)))))

(reg-event-db
 :browser-integration/manifest-statuses-loaded
 (fn [db [_event-id statuses]]
   (assoc-in db [:app-settings :browser-manifest-statuses] statuses)))

(reg-event-db
 :browser-integration/reconnect-confirm-dialog-show
 (fn [db [_event-id status]]
   (assoc-in db [:app-settings :browser-reconnect-confirm-dialog]
             {:dialog-show true
              :status status})))

(reg-event-db
 :browser-integration/reconnect-confirm-dialog-close
 (fn [db [_event-id]]
   (assoc-in db [:app-settings :browser-reconnect-confirm-dialog] nil)))

(defn- add-browser [browsers browser-id]
  (if (some #(= browser-id %) browsers)
    (vec browsers)
    (conj (vec browsers) browser-id)))

(reg-event-db
 :browser-integration/reconnect-confirmed
 (fn [db [_event-id]]
   (let [browser-id (get-in db [:app-settings :browser-reconnect-confirm-dialog :status :browser-id])]
     (if (str/blank? browser-id)
       (assoc-in db [:app-settings :browser-reconnect-confirm-dialog] nil)
       (let [allowed-path [:app-settings :preference-data :browser-ext-support :allowed-browsers]
             reconnect-path [:app-settings :preference-data :browser-ext-support :reconnect-browsers]]
         (-> db
             (update-in allowed-path add-browser browser-id)
             (update-in reconnect-path add-browser browser-id)
             (assoc-in [:app-settings :browser-reconnect-confirm-dialog] nil)))))))

(reg-event-fx
 :app-settings-dialog-close
 (fn [{:keys [db]} [_event-id]]
   {:db (assoc-in db [:app-settings] settings-default-data)}))

(reg-event-db
 :app-settings-panel-select
 (fn [db [_event-id kw-panel]]
   (let [current (get-in db [:app-settings :panel])
         errors  (validate-required-fields db current)]
     (if (boolean (seq errors))
       (-> db (assoc-in [:app-settings :error-fields] errors))
       (-> db (assoc-in [:app-settings :panel] kw-panel)
           (assoc-in [:app-settings :error-fields] nil))))))

(reg-event-db
 :app-settings-field-update
 (fn [db [_event-id kw-field-name value]]
   (let [ks (into [:app-settings] (if (vector? kw-field-name)
                                    kw-field-name
                                    [kw-field-name]))

         current-panel (get-in db [:app-settings :panel])
         val (convert-value ks value)
         ;; Set the updated value 
         db (assoc-in db ks val)
         db (if (= ks [:app-settings :preference-data :backup :dir])
              (assoc-in db [:app-settings :backup-dir-user-selected] false)
              db)
         errors  (validate-required-fields db current-panel)
         db (-> db (assoc-in [:app-settings :error-fields] errors))]
     db)))

(reg-event-fx
 :app-settings-save
 (fn [{:keys [db]} [_event-id]]
   (if (backup-dir-needs-user-grant? db)
     {:dispatch [:app-settings/open-backup-dir-dialog true]}
     (let [{:keys [theme
                   language
                   session-timeout
                   clipboard-timeout
                   window-action-on-copy
                   backup
                   browser-ext-support
                   ssh-agent-support
                   auto-save
                   default-entry-category-groupings]} (-> db :app-settings :preference-data)]
       ;; ssh-agent-support rides the normal update-preference path like
       ;; browser-ext-support; the backend persists the flag and starts/stops the
       ;; listener when it changes (see AppState::update_preference).
       {:fx [[:bg-update-preference (as-map [theme
                                             language
                                             session-timeout
                                             clipboard-timeout
                                             window-action-on-copy
                                             backup
                                             browser-ext-support
                                             ssh-agent-support
                                             auto-save
                                             default-entry-category-groupings])]]}))))

(reg-event-fx
 :app-settings/open-backup-dir-dialog
 (fn [{:keys [db]} [_event-id save-after-select?]]
   (let [default-path (get-in db [:app-settings :preference-data :backup :dir])]
     (bg/open-directory-dialog
      (cond-> {}
        (not (str/blank? default-path))
        (assoc :default-path default-path))
      (fn [api-response]
        (when-let [selected-dir (check-error api-response)]
          (dispatch [:app-settings/backup-dir-selected selected-dir])
          (when save-after-select?
            (dispatch [:app-settings-save])))))
     {})))

(reg-event-db
 :app-settings/backup-dir-selected
 (fn [db [_event-id selected-dir]]
   (let [db (assoc-in db [:app-settings :preference-data :backup :dir] selected-dir)
         db (assoc-in db [:app-settings :backup-dir-user-selected] true)
         errors (validate-required-fields db (get-in db [:app-settings :panel]))]
     (assoc-in db [:app-settings :error-fields] errors))))

(reg-fx
 :bg-update-preference
 (fn [preference-data]
   (bg/update-preference preference-data
                         (fn [api-response]
                           (let [error (:error api-response)]
                             (if (and error (str/starts-with? error "BrowserManifestNeedsUserGrant:"))
                               ;; MAS sandbox: manifest directory needs a one-time NSOpenPanel grant.
                               ;; Payload format: "BrowserManifestNeedsUserGrant:<browser-id>|||<actual-dir>|||<start-dir>"
                               ;; start-dir is empty when actual-dir exists
                               (let [payload  (subs error (count "BrowserManifestNeedsUserGrant:"))
                                     parts    (str/split payload #"\|\|\|" 3)
                                     browser-id (str/trim (first parts))
                                     actual-dir (some-> (second parts) str/trim not-empty)
                                     start-dir (some-> (nth parts 2 nil) str/trim not-empty)]
                                 (dispatch [:browser-integration/needs-user-grant browser-id actual-dir start-dir]))
                               (when-not (on-error api-response)
                                 (dispatch [:common/load-app-preference])
                                 (dispatch [:app-settings-dialog-close]))))))))

(reg-sub
 :app-settings-dialog-data
 (fn [db _query-vec]
   (get-in db [:app-settings])))

(reg-sub
 :browser-manifest-statuses
 (fn [db _query-vec]
   (get-in db [:app-settings :browser-manifest-statuses])))

(reg-sub
 :app-settings-safari-extension-state
 (fn [db _query-vec]
   (get-in db [:app-settings :safari-extension-state])))

(reg-sub
 :browser-reconnect-confirm-dialog-data
 (fn [db _query-vec]
   (get-in db [:app-settings :browser-reconnect-confirm-dialog])))

(reg-sub
 :app-settings-modified
 (fn [db _query-vec]
   (let [undo-data (get-in db [:app-settings :undo-data])
         current-data (get-in db [:app-settings :preference-data])]
     (not= undo-data (select-keys current-data (keys undo-data))))))

(comment
  (-> @re-frame.db/app-db keys))
