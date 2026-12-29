(ns onekeepass.frontend.events.common
  "All common events that are used across many pages"
  (:require [cljs.core.async :refer [<! go go-loop timeout]]
            [clojure.string :as str]
            [onekeepass.frontend.background :as bg]
            [onekeepass.frontend.constants :as const :refer [ADD_TAG_PREFIX
                                                             DB_CHANGED]]
            [onekeepass.frontend.events.common-supports :as cmn-supports]
            [onekeepass.frontend.translation :refer-macros [tr-dlg-title tr-dlg-text] :refer [lstr-sm]]
            [onekeepass.frontend.utils :refer [contains-val? str->int
                                               utc-to-local-datetime-str]]
            [re-frame.core :refer [dispatch dispatch-sync reg-event-db
                                   reg-event-fx reg-fx reg-sub subscribe]]
            [re-frame.db :as rf-db]))

;; ns onekeepass.frontend.events.common-supports introduced 
;; to avoid dependency issue to use transalation fns
;; Re exporting these fns
(def check-error cmn-supports/check-error)

(def on-error cmn-supports/on-error)

(declare active-db-key)
(declare assoc-in-key-db)


;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;; Remote connections related ;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;

(defn remote-db-key?
  "True when db-key was minted by the remote-storage open/create flow
   (prefixed Sftp- or Webdav-)."
  [db-key]
  (and (string? db-key)
       (or (str/starts-with? db-key (str const/V-SFTP "-"))
           (str/starts-with? db-key (str const/V-WEBDAV "-")))))

(defn remote-db-key-display
  "Renders a remote db-key as a short, human-readable label like
   'Test1.kdbx (SFTP)' / 'db.kdbx (WebDAV)'. Returns nil if the db-key
   doesn't match the expected remote shape (caller falls back to db-key as-is)."
  [db-key]
  (when (remote-db-key? db-key)
    (let [[prefix label] (cond
                           (str/starts-with? db-key (str const/V-SFTP "-"))
                           [(str const/V-SFTP "-") "SFTP"]
         
                           (str/starts-with? db-key (str const/V-WEBDAV "-"))
                           [(str const/V-WEBDAV "-") "WebDAV"])
          ;; "<prefix>-<36-char-uuid>-<path>" — strip prefix and uuid+dash to
          ;; reach the path part, then take the trailing file name.
          after-prefix (subs db-key (count prefix))
         
          after-uuid (if (> (count after-prefix) 37)
                       (subs after-prefix 37)
                       after-prefix)
          ;; file-name (-> after-uuid (str/split #"/") last)
          ]
      #_(println "after-prefix after-uuid file-name" after-prefix after-uuid file-name)
      (str label after-uuid)
      #_(str label "/" (if (str/blank? file-name) after-uuid file-name))
      #_(str (if (str/blank? file-name) after-uuid file-name)
             " (" label ")"))))

(def ^:private document-portal-path-re
  ;; A sandboxed app is handed /run/user/<uid>/doc/<doc-id>/<file name> instead
  ;; of the path the user picked. The directory is an indirection the portal
  ;; creates per file per app - it is stable, but it names nothing the user
  ;; would recognise.
  #"^/run/user/\d+/doc/[^/]+/(.+)$")

(defn document-portal-path-display
  "Renders an XDG document portal path as just the file name. Returns nil for
   any other path, so callers can fall back to the db-key as-is."
  [db-key]
  (second (re-matches document-portal-path-re db-key)))

(defn db-key-display
  "Label to show for a db-key in the recent-files lists. Falls back to the
   db-key itself, which is what a plain local path should show. Both call sites
   keep the full db-key in a tooltip, so this only decides the visible line."
  [db-key]
  (or (remote-db-key-display db-key)
      (document-portal-path-display db-key)
      db-key))

;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;

(defn sync-initialize
  "Called just before rendering to set all requied values in re-frame db"
  []
  ;;(re-frame.core/dispatch-sync [:initialise-db]) 
  (dispatch-sync [:custom-icons/load-custom-icons])
  (dispatch-sync [:init-process]))

;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;

(defn open-file-explorer-on-click
  "Shows OS specific file explorer dialog to pick a from the local file system
   The promise on resolve returns the picked file which is dispatched 
   to the passed 'kw-dispatch-name'
  "
  [kw-dispatch-name]
  (bg/open-file-dialog (fn [api-response]
                         (let [file-name (check-error api-response)]
                           ;; file-name may be nil if user cancelled the open file dialog without picking a file
                           (dispatch [kw-dispatch-name file-name])))))

;;;;;;;;;;;;;;;;;;;;;;;; System Info and Preference ;;;;;;;;;;;;;;;;;;;;

(declare set-session-timeout)
(declare set-clipboard-timeout)

#_(defn load-language-translation-completed []
    (dispatch [:load-language-translation-complete]))

(defn new-db-full-file-name [app-db db-name]
  (let [document-dir (-> app-db :standard-dirs :document-dir)
        path-sep (:path-sep app-db)]
    (str document-dir path-sep "OneKeePass" path-sep db-name ".kdbx")))

(defn clear-recent-files []
  (bg/clear-recent-files (fn [api-response]
                           (when-not (on-error api-response)
                             (dispatch [:clear-recent-files-done])))))

(defn open-recent-dialog-show []
  (dispatch [:open-recent/dialog-show]))

(defn open-recent-dialog-hide []
  (dispatch [:open-recent/dialog-hide]))

(defn open-recent-dialog-data []
  (subscribe [:open-recent/dialog-data]))

(defn remove-recent-file [file-name]
  (bg/remove-recent-file
   file-name
   (fn [api-response]
     (when-not (on-error api-response)
       (dispatch [:open-recent/remove-file-done file-name])))))

(defn recent-files []
  (subscribe [:recent-files]))

(defn app-preference-loading-completed []
  (subscribe [:app-preference-loading-completed]))

(defn ssh-agent-mode []
  (subscribe [:ssh-agent-mode]))

(defn ssh-agent-enabled? []
  (subscribe [:ssh-agent-enabled?]))

(defn ssh-agent-client-mode? []
  (subscribe [:ssh-agent-client-mode?]))

(defn language-translation-loading-completed []
  (subscribe [:language-translation-loading-completed]))

(defn app-theme []
  (subscribe [:app-theme]))

(defn app-theme-light? []
  (subscribe [:app-theme-light]))

(defn app-version []
  (subscribe [:app-version]))

(defn is-dev-mode? []
  (subscribe [:dev-mode]))

;; True when the running binary was compiled with the `mas-build` Cargo
;; feature (Mac App Store variant). Used to hide UI affordances that map to
;; functionality kernel-blocked under App Sandbox or otherwise unavailable
;; in MAS — currently the entry-context "Auto-type" menu item.
(defn is-mas-build? []
  (subscribe [:mas-build]))

;; True when running inside a Flatpak. Used to show the Browser Integration and
;; SSH Agent settings disabled with a reason: the sandbox cannot write the
;; native-messaging manifest into a browser's config dir, and the agent socket
;; is not known to be reachable from outside the sandbox.
(defn is-flatpak-build? []
  (subscribe [:flatpak-build]))

;; False on Linux Wayland, where the app cannot hand focus to another app's
;; window. Used to show the "Send window to background" choice disabled.
(defn send-to-background-supported? []
  (subscribe [:send-to-background-supported]))

(defn biometric-type-available []
  (subscribe [:biometric-type-available]))

(defn os-name []
  (subscribe [:os-name]))

(defn os-version []
  (subscribe [:os-version]))

(defn arch []
  (subscribe [:arch]))

(defn open-url [url]
  (bg/open-url url
               (fn [api-response]
                 (on-error api-response)))
  #_(dispatch [:common/bg-open-url [url]]))

(defn app-preference-phrase-generator-options [app-db]
  (-> app-db :app-preference :password-gen-preference :phrase-generator-options))

(defn app-preference-password-generation-options [app-db]
  (-> app-db :app-preference :password-gen-preference :password-generation-options))

(reg-event-fx
 :init-process
 (fn [{:keys [_db]} [_event-id]]
   {:fx [[:bg-system-info-with-preference]
         [:bg-init-timers]]}))

(reg-fx
 :bg-system-info-with-preference
 (fn []
   (bg/system-info-with-preference
    (fn [api-response]
      (when-let [sys-info (check-error api-response)]
        #_(println "System info with preference loaded is " sys-info)
        (dispatch [:load-system-info-with-preference-complete sys-info]))))))

(reg-fx
 :bg-init-timers
 (fn []
   (bg/init-timers #(on-error %))))

(defn- add-platform-class
  "Adds a marker class on body so that css rules in custom.css can target one platform.
   platform-windows: the scrollbar styling; styling ::-webkit-scrollbar on macOS/Linux
   would disable their native auto-hiding overlay scrollbars.
   platform-linux: hiding the overlay scrollbars while a menu is open"
  [os-name]
  (condp = os-name
    const/WINDOWS (-> js/document .-body .-classList (.add "platform-windows"))
    const/LINUX (-> js/document .-body .-classList (.add "platform-linux"))
    nil))

(reg-event-fx
 :load-system-info-with-preference-complete
 (fn [{:keys [db]} [_event-id {:keys [standard-dirs
                                      os-name
                                      os-version
                                      arch
                                      path-sep
                                      biometric-type-available
                                      dev-mode
                                      mas-build
                                      flatpak-build
                                      send-to-background-supported
                                      preference]}]]
   (set-session-timeout (:session-timeout preference))
   (set-clipboard-timeout (:clipboard-timeout preference))
   (add-platform-class os-name)
   ;;(println "os-name os-version arch path-sep preference -- " os-name os-version arch path-sep preference)
   {:db (-> db
            (assoc :app-preference preference)
            (assoc :standard-dirs standard-dirs)
            (assoc :path-sep path-sep)
            (assoc :biometric-type-available biometric-type-available)
            (assoc :os-name os-name)
            (assoc :os-version os-version)
            (assoc :arch arch)
            (assoc :dev-mode dev-mode)
            (assoc :mas-build mas-build)
            (assoc :flatpak-build flatpak-build)
            (assoc :send-to-background-supported send-to-background-supported)
            (assoc-in [:background-loading-statuses :app-preference] true))}))

(reg-event-db
 :common/load-app-preference
 (fn [db [_event-id]]
   (bg/read-app-preference
    (fn [api-response]
      (when-let [preference (check-error api-response)]
        (dispatch [:load-app-preference-complete preference]))))
   db))

(reg-event-fx
 :load-app-preference-complete
 (fn [{:keys [db]} [_event-id preference]]
   ;; A temp side effect call. Need to move to a reg-fx call
   (set-session-timeout (:session-timeout preference))
   (set-clipboard-timeout (:clipboard-timeout preference))
   {:db (assoc db :app-preference preference)}))

;; Called after loading the language translation texts
(reg-event-fx
 :common/load-language-translation-complete
 (fn [{:keys [db]} [_event-id]]
   {:db (assoc-in db [:background-loading-statuses :load-language-translation] true)}))

(reg-event-db
 :common/reset-load-language-translation-status
 (fn [db [_event-id]]
   (assoc-in db [:background-loading-statuses :load-language-translation] false)))

(reg-event-fx
 :clear-recent-files-done
 (fn [{:keys [db]} [_event-id]]
   {:db (assoc-in db [:app-preference :recent-files] [])}))

(reg-event-db
 :open-recent/dialog-show
 (fn [db [_event-id]]
   (assoc-in db [:open-recent :dialog-show] true)))

(reg-event-db
 :open-recent/dialog-hide
 (fn [db [_event-id]]
   (assoc-in db [:open-recent :dialog-show] false)))

(reg-event-db
 :open-recent/remove-file-done
 (fn [db [_event-id file-name]]
   ;; recent-files entries are now {:path "..." :bookmark "..."} — match by :path.
   (update-in db [:app-preference :recent-files]
              (fn [files] (vec (remove #(= (:path %) file-name) files))))))

(reg-sub
 :open-recent/dialog-data
 (fn [db _]
   (get db :open-recent)))

(reg-sub
 :recent-files
 :<- [:app-preference]
 (fn [pref _query-vec]
   ;; The Rust side stores entries as {:path "..." :bookmark "..."} so the
   ;; macOS sandbox can reopen the file. Frontend only needs the paths;
   ;; flatten here so all consumers see a vector of strings unchanged.
   (mapv :path (:recent-files pref))))

(defn recent-file-key-file
  "Returns the key file remembered for the recent entry 'db-file-name' or nil"
  [app-db db-file-name]
  (->> (get-in app-db [:app-preference :recent-files])
       (some #(when (= (:path %) db-file-name) (:key-file %)))))

(reg-sub
 :app-theme
 :<- [:app-preference]
 (fn [pref _query-vec]
   (:theme pref)))

(reg-sub
 :app-theme-light
 :<- [:app-preference]
 (fn [pref _query-vec]
   ;; valid values (:theme pref) => light or dark
   (= "light" (:theme pref))))

(reg-sub
 :ssh-agent-mode
 :<- [:app-preference]
 (fn [pref _query-vec]
   (or (get-in pref [:ssh-agent-support :mode]) const/SSH_AGENT_MODE_AGENT)))

(reg-sub
 :ssh-agent-enabled?
 :<- [:app-preference]
 (fn [pref _query-vec]
   (boolean (get-in pref [:ssh-agent-support :enabled]))))

(reg-sub
 :ssh-agent-client-mode?
 :<- [:ssh-agent-mode]
 (fn [mode _query-vec]
   (= mode const/SSH_AGENT_MODE_CLIENT)))

(reg-sub
 :app-version
 :<- [:app-preference]
 (fn [pref _query-vec]
   (:version pref)))

(reg-sub
 :app-preference-loading-completed
 (fn [db _query-vec]
   (get-in db [:background-loading-statuses :app-preference] false)))

(reg-sub
 :language-translation-loading-completed
 (fn [db _query-vec]
   (get-in db [:background-loading-statuses :load-language-translation] false)))

(reg-sub
 :app-preference
 (fn [db _query-vec]
   (:app-preference db)))

(reg-sub
 :biometric-type-available
 (fn [db _query-vec]
   (:biometric-type-available db)))

(reg-sub
 :os-name
 (fn [db _query-vec]
   (:os-name db)))

(reg-sub
 :os-version
 (fn [db _query-vec]
   (:os-version db)))

(reg-sub
 :arch
 (fn [db _query-vec]
   (:arch db)))

(reg-sub
 :dev-mode
 (fn [db _query-vec]
   (:dev-mode db)))

(reg-sub
 :mas-build
 (fn [db _query-vec]
   (:mas-build db)))

(reg-sub
 :flatpak-build
 (fn [db _query-vec]
   (:flatpak-build db)))

(reg-sub
 :send-to-background-supported
 (fn [db _query-vec]
   (:send-to-background-supported db)))

;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;

(defn db-opened
  "Updates the db list and current active db key when a new kdbx database is loaded
  The args are the re-frame 'app-db' and KdbxLoaded struct returned by backend API.
  Returns the updated app-db
  "
  [app-db {:keys [db-key database-name file-name key-file-name]}] ;;kdbx-loaded
  (let [app-db  (if (nil? (:opened-db-list app-db)) (assoc app-db :opened-db-list []) app-db)]
    (-> app-db
        (assoc :current-db-file-name db-key)
        ;; TODO: Need to avoid duplicate entries for the same db-key. 
        ;;       This should be done in open db dialog validation itself (?)
        (update-in [:opened-db-list] conj {:db-key db-key
                                           :database-name database-name
                                           :file-name file-name
                                           :key-file-name key-file-name
                                           :user-action-time (js/Date.now)
                                           ;;:database-name (:database-name meta)
                                           }))))

(defn update-db-opened
  "Updates the db list and current active db key when a new kdbx database is loaded
  The args are the re-frame 'app-db' and KdbxLoaded struct returned by backend API.
  Returns the updated app-db
  "
  [app-db {:keys [db-key database-name file-name key-file-name]}] ;;kdbx-loaded
  (let [app-db  (if (nil? (:opened-db-list app-db)) (assoc app-db :opened-db-list []) app-db)]
    (-> app-db
        (update-in [:opened-db-list] conj {:db-key db-key
                                           :database-name database-name
                                           :file-name file-name
                                           :key-file-name key-file-name
                                           :user-action-time (js/Date.now)}))))

(defn active-db-key
  ;; To be called only in react components as it used 'subscribe' (i.e in React context)
  ([]
   (subscribe [:current-db-file-name]))
  ;; Used in reg-event-db , reg-event-fx by passing the main re-frame global 'app-db'
  ([app-db]
   (:current-db-file-name app-db)))

;; Should be avoid using
#_(defn current-active-db-key
    "Returns the current active db key as a plain value by reading app-db directly.
  Safe to call outside a React reactive context (e.g. from click/event handlers)."
    []
    (:current-db-file-name @rf-db/app-db))

;; db-file-name is the same as db-key
(def active-db-file-name active-db-key)

(defn set-active-db-key
  "Sets the new current active db"
  [db-key]
  (dispatch [:common/change-active-db-complete db-key]))

(defn set-active-db-key-direct
  "Called to set the current db to the given db-key and thus making it active
   It is assumed that the 'db-key' is already available in the opened db list
   Returns the updated app-db map
    "
  [app-db db-key]
  (assoc app-db :current-db-file-name db-key))

;; Reports the active (focused) db-key to the backend so the browser extension
;; can pre-select it in the passkey-creation picker. Fire-and-forget; db-key may
;; be nil (e.g. when the last db is closed).
(reg-fx
 :bg-set-active-db-key
 (fn [db-key]
   (bg/set-active-db-key db-key (fn [_api-response]))))

(defn opened-db-list
  "Gets an atom to get all opened db summary list if app-db is not passed"
  ([]
   (subscribe [:opened-db-list]))
  ([app-db]
   (:opened-db-list app-db)))

(defn opened-db-keys
  "Gets the list of db keys of all opened dbs in UI"
  [app-db]
  (mapv (fn [m] (:db-key m)) (:opened-db-list app-db)))

(defn reorder-opened-db-list
  "Moves the tab for from-db-key to the position occupied by to-db-key"
  [from-db-key to-db-key]
  (dispatch [:common/reorder-opened-db-list from-db-key to-db-key]))

(defn current-opened-db
  "Called to get the currently active database's info 
   as map - keys are [db-key database-name file-name key-file-name]
   from the opened db list (found in :opened-db-list ) "
  [app-db]
  (let [db-key (active-db-key app-db)]
    (first (filter (fn [m] (= db-key (:db-key m))) (:opened-db-list app-db)))))

(defn is-in-opend-db-list [db-file-name db-list]
  ;; Using (boolean (seq a)) instead of (not (empty? a))
  (-> (filter (fn [m] (= (:db-key m) db-file-name)) db-list) seq boolean))

(defn assoc-in-key-db
  "Called to associate the value in 'v' to the keys 'ks' location 
  in the db for the currently selected db key and then updates the main db 
  with this new key db
  Returns the main db 
  "
  [app-db ks v]
  ;;Get current db key and update that map with v in ks
  ;;Then update the main db
  (let [kdbx-db-key (active-db-key app-db)
        kdb (get app-db kdbx-db-key)]
    (assoc app-db kdbx-db-key (assoc-in kdb ks v))))

(defn assoc-in-with-db-key
  "Called to associate the value in 'v' to the keys 'ks' location 
  in the db for the selected db key and then updates the main db 
  with this new key db
  Returns the main db 
  "
  [app-db db-key ks v]
  ;;Get db with db_key and update that map with v in ks
  ;;Then update the main db
  (let [kdb (get app-db db-key)]
    (assoc app-db db-key (assoc-in kdb ks v))))

#_(defn get-in-key-db
    "Gets the value for the key lists from an active kdbx content"
    [app-db ks]
    ;; First we get the kdbx content map and then supplied keys 'ks' used to get the actual value
    (get-in app-db (into [(active-db-key app-db)] ks)))

(defn get-in-key-db
  "Gets the value for the key lists from an active kdbx content"
  ([app-db ks]
   ;; First we get the kdbx content map and then supplied keys 'ks' used to get the actual value
   ;; ks may be single kw or vec of keywords
   (get-in app-db (into [(active-db-key app-db)] ks)))
  ([app-db ks default]
   (get-in app-db (into [(active-db-key app-db)] ks) default)))

(defn get-in-with-db-key
  "Gets the value for the key lists from an active kdbx content"
  ([app-db db-key ks]
   ;; ks may be single kw or vec of keywords
   (get-in app-db (into [db-key] ks)))

  ([app-db db-key ks default]
   (get-in app-db (into [db-key] ks) default)))

(defn save-as
  "Called when user wants to save a modified db to another name"
  []
  (dispatch [:common/save-db-file-as false]))


(defn default-entry-category
  "Gets the default category option that is set in preference 
   to show in the entry category bottom panel"
  [app-db]
  (-> app-db :app-preference :default-entry-category-groupings))


(defn app-preference
  "Gets the current loaded app preference"
  [app-db]
  (-> app-db :app-preference))

;; Called after creating a new database or after opening an existing database
(reg-event-fx
 :common/kdbx-database-opened
 (fn [{:keys [db]} [_event-id kdbx-loaded]]
   {:db (db-opened db kdbx-loaded)
    :fx [[:dispatch [:common/kdbx-database-loading-complete kdbx-loaded]]]}))

(reg-event-fx
 :common/kdbx-database-loading-complete
 (fn [{:keys [db]} [_event-id {:keys [db-key] :as _kdbx-loaded}]]
   {:fx [[:bg-set-active-db-key db-key]
         [:dispatch [:load-all-tags]]
         [:dispatch [:group-tree-content/load-groups]]
         ;; true => once the category data finishes loading, auto-select
         ;; "All Entries" and load its entry list so the middle/right panes
         ;; are not blank right after the db is opened
         [:dispatch [:entry-category/category-data-load-start
                     (-> db :app-preference :default-entry-category-groupings)
                     true]]
         [:dispatch [:common/load-entry-type-headers]]
         [:dispatch [:custom-icons/load]]
         [:dispatch [:common/message-snackbar-open
                     (lstr-sm 'dbOpened {:dbFileName db-key})]]
         ;; This db may have AutoOpen group
         [:dispatch [:auto-open/verify-and-load db-key]]]}))

(reg-event-fx
 :common/reload-on-merge
 (fn [{:keys [db]} [_event-id]]
   {:fx [[:dispatch [:load-all-tags]]
         [:dispatch [:entry-form-ex/show-welcome]]
         [:dispatch [:group-tree-content/load-groups]]
         [:dispatch [:entry-category/category-data-load-start
                     (-> db :app-preference :default-entry-category-groupings)]]
         [:dispatch [:common/load-entry-type-headers]]
         [:dispatch [:custom-icons/refresh]]
         [:dispatch [:entry-list/entry-updated]]]}))

;; A common refresh all forms after an entry form changes - delete, put back , delete permanent
(reg-event-fx
 :common/refresh-forms
 (fn [{:keys [_db]} [_event-id]]
   {:fx [[:dispatch [:entry-form-ex/show-welcome]]
         [:dispatch [:group-tree-content/load-groups]]
         [:dispatch [:entry-category/reload-category-data]]
         [:dispatch [:entry-list/entry-updated]]]}))

;; A common refresh all forms after an entry form changes - delete, put back , delete permanent
(reg-event-fx
 :common/refresh-forms-2
 (fn [{:keys [_db]} [_event-id]]
   {:fx [[:dispatch [:entry-form-ex/show-welcome]]
         [:dispatch [:group-tree-content/load-groups]]
         [:dispatch [:entry-category/reload-category-data]]
         [:dispatch [:entry-list/clear-entry-items]]
         [:dispatch [:find-entries/reload-if-shown]]]}))

(defn- save-db-full-file-name
  [save-as-file-name]
  (str save-as-file-name
       "-"
       (utc-to-local-datetime-str (js/Date.) "yyyy-MM-dd HH mm ss")
       ".kdbx"))

(reg-event-fx
 :common/save-db-file-as
 (fn [{:keys [db]} [_event-id backup?]]
   (let [save-as-file-name  (-> db current-opened-db :file-name (str/split #"\.") first)
         save-as-file-name (save-db-full-file-name save-as-file-name)
         file-chooser-callback-fn (fn [full-file-name]
                                    (when-not (nil? full-file-name)
                                      (if backup?
                                        (dispatch [:save-backup-start full-file-name])
                                        (dispatch [:save-as-start full-file-name]))))]

     {:fx [[:dispatch [:common/save-file-dialog save-as-file-name file-chooser-callback-fn]]]})))

(reg-event-fx
 :common/save-file-dialog
 (fn [{:keys [_db]} [_event-id file-name callback-fn]]
   ;; file-name is just the file name and not full path
   ;; callback-fn is a function that receives the full-file-name on user selection or nil if the dialog is cancelled
   (bg/save-file-dialog {:default-path file-name} callback-fn)
   {}))

(reg-event-fx
 :save-as-start
 (fn [{:keys [db]} [_event-id full-file-name]]
   (if-not (nil? full-file-name)
     {:fx [[:dispatch [:common/progress-message-box-show
                       "Save As"
                       "Database saving is in progress...."]]
           [:bg-save-as-kdbx [(active-db-key db) full-file-name]]]}
     {})))

(reg-fx
 :bg-save-as-kdbx
 (fn [[db-key full-file-name]]
   (bg/save-as-kdbx db-key full-file-name
                    (fn [api-response]
                      (when-let [new-db-key (check-error api-response)]
                        (dispatch [:save-as-completed new-db-key]))))))

(reg-event-fx
 :save-backup-start
 (fn [{:keys [db]} [_event-id full-file-name]]
   (if-not (nil? full-file-name)
     {:fx [[:dispatch [:common/progress-message-box-show
                       "Save Backup"
                       "Database saving is in progress...."]]
           [:bg-save-backup-kdbx [(active-db-key db) full-file-name]]]}
     {})))

(reg-fx
 :bg-save-backup-kdbx
 (fn [[db-key full-file-name]]
   (bg/save-to-db-file db-key full-file-name
                       (fn [api-response]
                         (dispatch [:common/progress-message-box-hide])
                         (when-not (on-error api-response)
                           (dispatch [:common/message-snackbar-open
                                      (lstr-sm 'dbBackupCompleted)]))))))

(reg-event-fx
 :save-as-completed
 (fn [{:keys [db]} [_event-id kdbx-loaded]]
   (let [old-key (:current-db-file-name db)]
     {:fx [[:dispatch [:common/progress-message-box-hide]]
           [:dispatch [:close-kdbx-completed old-key]]
           [:dispatch [:common/kdbx-database-opened kdbx-loaded]]]})))

(reg-event-fx
 :common/close-kdbx-db
 (fn [{:keys [_db]}  [_event-id db-key]]
   (bg/close-kdbx db-key
                  (fn [api-response]
                    (when-not (on-error api-response)
                      (dispatch [:close-kdbx-completed db-key]))))
   {}))

;; This event will clean up the local db list and set the next current active db
;; The backend db is closed in :common/close-kdbx-db event
(reg-event-fx
 :close-kdbx-completed
 (fn [{:keys [db]} [_event-id db-key]]
   (let [;; Remove the closed db-key summary map from list
         dbs (filterv (fn [m] (not= (:db-key m) db-key)) (:opened-db-list db))
         ;; For now make the last db if any as the active one  
         next-active-db-key (if (empty? dbs) nil (:db-key (last dbs)))]
     {:db (-> db
              (assoc :opened-db-list dbs)
              (assoc :current-db-file-name next-active-db-key)
              (dissoc db-key))
      :fx [[:bg-set-active-db-key next-active-db-key]
           [:dispatch [:common/message-snackbar-open
                       (lstr-sm 'dbClosed {:dbFileName db-key})]]
           [:dispatch [:common/load-app-preference]]]})))

;;;;;;;;;;;;;;;;;;;;;;;;;;;; DB Lock/Unlock ;;;;;;;;;;;;;;;;;;;;;

;; Drops the TOTP codes held for the entry list rows of a database (see events.entry-list-otp).
;; Closing a database needs no such call - its whole key-db goes with it - but locking keeps
;; the key-db, and a locked database must not leave live codes behind in app-db.
;; Done here as a plain db update because every lock path already has the db in hand, and
;; there are several of them
(defn- drop-entry-list-otps [app-db db-key]
  (if (contains? app-db db-key)
    (update app-db db-key dissoc :entry-list-otp)
    app-db))

#_(defn locked? []
    (subscribe [:common/current-db-locked]))

(defn locked?
  ([]
   (subscribe [:common/current-db-locked]))
  ;; Following two fns access the app-db directly
  ([app-db]
   ;; Current db key is used
   (boolean (get-in-key-db app-db [:locked])))
  ([app-db db-key]
   ;; Finds out whether the db that has the db-key is locked or not
   (boolean (get-in app-db [db-key :locked]))))

(defn unlock-current-db
  "Unlocks the database using biometric option if available"
  [biometric-type]
  (if (= biometric-type const/NO_BIOMETRIC)
    (dispatch [:open-db-form/dialog-show-on-current-db-unlock-request])
    (dispatch [:open-db-form/authenticate-with-biometric])))

(reg-event-fx
 :common/lock-current-db
 (fn [{:keys [db]} [_event-id]]
   {:db (-> db
            (assoc-in-key-db [:locked] true)
            (drop-entry-list-otps (active-db-key db)))
    :fx [[:bg-lock-kdbx [(active-db-key db)]]
         [:dispatch [:common/show-content :locked-content]]]}))

(reg-fx
 :bg-lock-kdbx
 (fn [[db-key]]
   (bg/lock-kdbx db-key (fn [api-response]
                          (when-not (on-error api-response)
                            ;; Add any relevant dispatch calls here
                            ;;(println "Database is locked")
                            #())))))

;; Locks every open database that is currently unlocked (the "Lock All Databases"
;; menu). Encrypts each in the backend via bg lock-kdbx and switches its UI to the
;; lock screen. Unsaved edits are preserved by the in-place lock and restored on
;; unlock, so no save prompt is shown for this bulk action.
(reg-event-fx
 :common/lock-all-dbs
 (fn [{:keys [db]} [_event-id]]
   (let [unlocked-keys (->> (:opened-db-list db)
                            (map :db-key)
                            (remove (fn [db-key] (get-in db [db-key :locked]))))
         db (reduce (fn [db db-key]
                      (-> db (assoc-in [db-key :locked] true)
                          (assoc-in [db-key :show-content] :locked-content)
                          (drop-entry-list-otps db-key)))
                    db unlocked-keys)]
     {:db db
      :fx (into [[:dispatch [:db-settings/notify-screen-locked]]]
                (mapv (fn [db-key] [:bg-lock-kdbx [db-key]]) unlocked-keys))})))

;; Restarts the session timeout of a database by recording the current time as its
;; last user action time
(defn- reset-user-action-time [app-db db-key]
  (assoc app-db :opened-db-list
         (mapv (fn [m]
                 (if (= db-key (:db-key m))
                   (assoc m :user-action-time (js/Date.now))
                   m))
               (:opened-db-list app-db))))

;; Dispatched from a open-db-form event
(reg-event-fx
 :common/kdbx-database-unlocked
 (fn [{:keys [db]} [_event-id _kdbx-loaded]]
   {:db (-> db
            (assoc-in-key-db [:locked] false)
            ;; The unlock may come from outside the main content (e.g. the tool bar), where
            ;; no user action is recorded. Without this the next timeout check locks it again
            (reset-user-action-time (active-db-key db)))
    :fx [;; TODO: Combine these reset calls with 'common/kdbx-database-loading-complete'
         ;; The active db-key is already set to this db by the unlock caller.
         [:bg-set-active-db-key (active-db-key db)]
         [:dispatch [:load-all-tags]]
         [:dispatch [:group-tree-content/load-groups]]
         [:dispatch [:entry-category/category-data-load-start
                     (-> db :app-preference :default-entry-category-groupings)]]
         [:dispatch [:common/load-entry-type-headers]]
         [:dispatch [:common/show-content :group-entry]]

         ;; Quick unlock, just gets the data from memory on successful
         ;; authentication using existing credential
         ;; If the file watcher already flagged an external change while the db was locked,
         ;; show the merge/reload dialog directly — otherwise do the normal verify check.
         ;; For a remote db there is no local file to stat; use the remote-mtime
         ;; poll instead so external changes are surfaced via the same dialog flow.
         (cond
           (get-in db [(active-db-key db) :external-change-pending])
           [:dispatch [:external-db-change/check-external-change-pending (active-db-key db)]]

           (remote-db-key? (active-db-key db))
           [:dispatch [:external-db-change/poll-open-remote-dbs]]

           :else
           [:bg-read-and-verify-db-file [(active-db-key db)]])]}))

;; Dispatched when the browser extension creates/updates a passkey in a db.
;; entry-uuid/group-uuid/entry-type-uuid/entry-type-name/tags identify the entry
;; the passkey was stored on (the passkey may update an existing entry, or create
;; a new entry in an existing or brand new group).
;;
;; Hybrid behaviour:
;;  - When the affected db is the currently active one, refresh the data and
;;    navigate the category/entry-list/entry-form panels to the affected entry
;;    (reusing the same view-refresh path as an in-app insert). The entry's type
;;    and tags allow precise navigation under :type / :tag groupings.
;;  - Otherwise the user is working elsewhere, so we do not steal focus - just
;;    flag that db for a deferred refresh (its UI data is cached per db-key and
;;    cannot be reloaded safely while another db is active) and show a snackbar.
;;    The refresh runs when the user next switches to that db.
(reg-event-fx
 :common/passkey-db-data-changed
 (fn [{:keys [db]} [_event-id db-key entry-uuid group-uuid entry-type-uuid entry-type-name tags]]
   ;;(println "in :common/passkey-db-data-changed refreshing db" db-key)
   (if (= db-key (active-db-key db))
     {:fx [[:dispatch [:load-all-tags]]
           [:dispatch [:common/load-entry-type-headers]]
           [:dispatch [:custom-icons/refresh]]
           ;; Reloads category + group-tree counts (preserving the current
           ;; grouping), selects the entry's group/category, loads its entry
           ;; list and selects the entry.
           [:dispatch [:entry-category/entry-inserted
                       entry-uuid group-uuid entry-type-uuid entry-type-name tags]]
           ;; Show the affected entry in the form panel
           [:dispatch [:entry-form-ex/find-entry-by-id entry-uuid]]
           [:dispatch [:common/message-snackbar-open (lstr-sm 'passkeySaved)]]]}
     ;; Target a specific (non-active) db-key directly - assoc-in-key-db cannot be
     ;; used here as it always writes to the active db. Name the db in the message
     ;; since the user is not currently looking at it.
     (let [db-name (or (some (fn [m] (when (= db-key (:db-key m)) (:database-name m)))
                             (:opened-db-list db))
                       db-key)]
       {:db (assoc-in db [db-key :passkey-refresh-pending] true)
        :fx [[:dispatch [:common/message-snackbar-open
                         (lstr-sm 'passkeySavedToDb {:dbName db-name})]]]}))))

;; Refreshes the now-active db's panels after a passkey was added to it while it
;; was not the active db. Dispatched from :common/change-active-db-complete.
(reg-event-fx
 :common/passkey-refresh-pending-db
 (fn [{:keys [db]} [_event-id]]
   {:db (assoc-in-key-db db [:passkey-refresh-pending] nil)
    :fx [[:dispatch [:load-all-tags]]
         [:dispatch [:group-tree-content/load-groups]]
         [:dispatch [:entry-category/reload-category-data]]
         ;; Reload the entry list for the db's currently selected category/group
         ;; so a passkey entry added while this db was inactive becomes visible.
         [:dispatch [:entry-list/entry-updated]]
         [:dispatch [:common/load-entry-type-headers]]
         [:dispatch [:custom-icons/refresh]]]}))


;; Called to detect whether database has been changed externally or not
(reg-fx
 :bg-read-and-verify-db-file
 (fn [[db-key]]
   (bg/read-and-verify-db-file db-key
                               (fn [api-response]
                                 ;; If the database change detected, we receive 
                                 ;; {:error const/DB_CHANGED }
                                 (when-not (on-error
                                            api-response
                                            #(dispatch [:database-change-detected %]))
                                   ;; When there is no database change, nothing is done
                                   #())))))

(reg-event-fx
 :database-change-detected
 (fn [{:keys [db]} [_event-id error]]
   ;; Need to check error code for specific value ''
   ;; if we have unsaved data, need to give user options for the next actions
   (if (and (= error DB_CHANGED) (get-in-key-db db [:db-modification :save-pending]))
     {:fx [[:dispatch [:common/error-info-box-show {:title (tr-dlg-title databaseChanged)
                                                    :message (str (tr-dlg-text "databaseChangedTxt1") "." " " (tr-dlg-text "databaseChangedTxt2"))}]]]}
     {:fx [[:dispatch [:reload-database]]]})))

(reg-event-fx
 :reload-database
 (fn [{:keys [db]} [_event-id]]
   {;; Here we are clearing all previous values of the current database 
    ;; before reading database from file and decrypting
    :db (assoc-in db [(active-db-key db)] nil)
    :fx [[:dispatch [:common/progress-message-box-show
                     "Database modification detected"
                     "Reloading the modified database. Please wait..."]]
         [:bg-reload-kdbx [(active-db-key db)]]]}))

;; reads database from file and decrypts
(reg-fx
 :bg-reload-kdbx
 (fn [[db-key]]
   (bg/reload-kdbx db-key (fn [api-response]
                            (when-let [kdbx-loaded (check-error
                                                    api-response
                                                    #(dispatch [:reload-database-error %]))]
                              (dispatch [:common/kdbx-database-loading-complete kdbx-loaded])
                              (dispatch [:common/progress-message-box-hide]))))))

;; On quick unlock, if the reloading tried fails, then we show 
;; the login dialog
;; Reloading can fail if the credentials to decrypt the database database has changed
;; Or if the database moved/deleetd/renamed from its last known location
(reg-event-fx
 :reload-database-error
 (fn [{:keys [db]} [_event-id error]]
   {:fx [[:dispatch [:common/progress-message-box-hide]]
         [:dispatch [:common/close-kdbx-db (active-db-key db)]]
         [:dispatch [:open-db-form/login-dialog-show-on-reload-error
                     {:file-name (active-db-key db)
                      :error-text error}]]]}))

(reg-sub
 :common/current-db-locked
 (fn [db _query-vec]
   (boolean (get-in-key-db db [:locked]))))

;;;;;; Tags Related Begin ;;;;;;;;;;

;;;Need to decide whether this event holder needs to be some other events/*.cljs file

(defn add-tag [tag]
  (dispatch [:add-tag tag]))

(defn all-tags []
  (subscribe [:all-tags]))

(def pat1 (re-pattern (str ADD_TAG_PREFIX ".*")))

;; will give something like  #"Add\s"
(def pat2 (re-pattern (str ADD_TAG_PREFIX "\\s")))

;; Also see onekeepass.frontend.common-components/tags-filter-options where the prefix
;; ADD_TAG_PREFIX is added and here we remove
;; Note: 
;; If the user adds a tag with exact name as ADD_TAG_PREFIX, this will break
;; Needs fixing to take care of such situations
(defn fix-tags-selection-prefix
  "Called on selecting one or more tags on the entry form"
  [tags]
  (let [ts (js->clj tags)
        ;;We need to remove prefix ADD_TAG_PREFIX for any new tag added 
        ts (mapv (fn [v]
                   (let [t (re-matches pat1 v)]
                     ;; t starts with ADD_TAG_PREFIX or not
                     (if (nil? t)
                       v
                       (let [nv (str/replace v pat2 "")]
                         ;; Add this new tag to all-tags
                         (add-tag nv) ;;side effect?
                         nv)))) ts)]
    ts))

(reg-event-db
 :add-tag
 (fn [db [_event-id tag]]
   (let [tags (get-in-key-db db [:tags :all])]
     (assoc-in-key-db db [:tags :all] (conj tags tag)))))

(reg-event-db
 :load-all-tags
 (fn [db [_event-id]]
   (bg/collect-entry-group-tags
    (active-db-key db)
    (fn [api-response]
      (when-let [result (check-error api-response)]
        (dispatch [:load-all-tags-completed result]))))
   db))

(reg-event-db
 :load-all-tags-completed
 (fn [db [_event-id result]]
   (assoc-in-key-db db
                    [:tags :all]
                    (into []
                          (concat (:entry-tags result)
                                  (:group-tags result))))))

;; Should we exclude "Favourites" tag from showing in all-tags ?
(reg-sub
 :all-tags
 (fn [db _query-vec]
   (get-in-key-db db [:tags :all])))

;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;; Entry types ;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;

(defn all-entry-type-headers
  ;; Returns an atom that holds list of all entry names and meant to be used in UI 
  ([]
   (subscribe [:all-entry-type-headers]))
  ([app-db]
   (let [{:keys [standard custom]} (get-in-key-db app-db [:entry-type-headers])]
     (vec (concat standard custom)))))

(defn is-custom-entry-type [entry-type-uuid]
  (subscribe [:is-custom-entry-type-uuid entry-type-uuid]))

;; Needs to be called during initial loading and also whenever new custom type
;; is added.
(reg-event-db
 :common/load-entry-type-headers
 (fn [db [_event-id]]
   ;; entry-type-headers call gets a map formed by struct EntryTypeHeaders
   (bg/entry-type-headers
    (active-db-key db)
    (fn [api-response]
      (when-let [et-headers-m (check-error api-response)]
        (dispatch [:load-entry-type-headers-completed et-headers-m]))))
   db))

(reg-event-db
 :load-entry-type-headers-completed
 (fn [db [_event-id et-headers-m]]
   #_(println "load-entry-type-headers-completed et-headers-m" et-headers-m)
   (assoc-in-key-db db [:entry-type-headers] et-headers-m)))

;; Gets a map formed by struct EntryTypeHeaders
(reg-sub
 :entry-type-headers
 (fn [db _query-vec]
   (get-in-key-db db [:entry-type-headers])))

(reg-sub
 :all-entry-type-headers
 :<- [:entry-type-headers]
 (fn [{:keys [standard custom]} _query-vec]
   (vec (concat standard custom))))

(reg-sub
 :is-custom-entry-type-uuid
 :<- [:entry-type-headers]
 (fn [{:keys [custom]} [_query-id entry-type-uuid]]
   ;; custom field is a vector with a list of  maps (EntryTypeHeader struct)
   ;; One matching member in custom vector need to be found to return true
   ;; We can use (boolean seq coll) to determine true or false or alternative we can use 
   ;; (->> custom (filter (fn [m] (= entry-type-uuid (:uuid m)))) count (= 1))
   (->> custom (filter (fn [m] (= entry-type-uuid (:uuid m)))) seq boolean)))

;;;;

;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;  Start Page related ;;;;;;;;;;;;;;;

(defn show-start-page []
  (subscribe [:start-page]))

(reg-sub
 :start-page
 (fn [db _query-vec]
   (if (:current-db-file-name db) false true)))

;;;;;;;;;;;;;;;;;;;;;;;;;;;;;  Start Page End ;;;;;;;;;;;;;;;;;;;;;;;;;;;


;; ;; Put an initial value into app-db.
;; ;; Using the sync version of dispatch means that value is in
;; ;; place before we go onto the next step.
;; ;;Need to add the following dispatch-sync in 'core.cljs' top 
;; ;;During development we can call this in the REPL to initialize the app-db
;; ;;(re-frame.core/dispatch-sync [:initialise-db]) 

(reg-event-db
 :initialise-db
 (fn [_db _event]              ;; Ignore both params (db and event)
   {:opened-db-list []}))

(reg-event-fx
 :common/change-active-db-complete
 (fn [{:keys [db]} [_event-id db-key]]
   {:db (assoc db :current-db-file-name db-key)
    :fx [[:bg-set-active-db-key db-key]
         ;; Same routing as after an unlock: a flagged change is shown straight
         ;; away, otherwise a remote db gets a fresh mtime check. No watcher
         ;; covers a remote file, and the window-focus poll does not fire while
         ;; the user stays inside the app, so this is the only check a tab
         ;; switch would otherwise get.
         (cond
           (get-in db [db-key :external-change-pending])
           [:dispatch [:external-db-change/check-external-change-pending db-key]]

           (and (remote-db-key? db-key) (not (locked? db db-key)))
           [:dispatch [:external-db-change/check-remote-db db-key]])
         ;; A passkey was added to this db (via the browser extension) while it
         ;; was not active; refresh its panels now that it is the active db.
         (when (get-in db [db-key :passkey-refresh-pending])
           [:dispatch [:common/passkey-refresh-pending-db]])]}))

(reg-sub
 :current-db-file-name
 (fn [db _query-vec]
   (:current-db-file-name db)))

(reg-sub
 :opened-db-list
 (fn [db _query-vec]
   (-> db :opened-db-list)))

(defn- vec-move
  "Moves the item at from-idx to to-idx within vector v"
  [v from-idx to-idx]
  (let [item    (nth v from-idx)
        without (into [] (keep-indexed #(when (not= %1 from-idx) %2) v))]
    (into [] (concat (subvec without 0 to-idx) [item] (subvec without to-idx)))))

(reg-event-db
 :common/reorder-opened-db-list
 (fn [db [_ from-db-key to-db-key]]
   (let [db-list  (:opened-db-list db)
         from-idx (first (keep-indexed #(when (= (:db-key %2) from-db-key) %1) db-list))
         to-idx   (first (keep-indexed #(when (= (:db-key %2) to-db-key) %1) db-list))]
     (if (and from-idx to-idx (not= from-idx to-idx))
       (assoc db :opened-db-list (vec-move db-list from-idx to-idx))
       db))))

;;;;;;;;;;;;;;; Message dialog ;;;;;;;;;;;;;

#_(defn show-message
    [title message]
    (dispatch [:common/message-box-show title message]))

(defn close-message-dialog []
  (dispatch [:message-box-hide]))

(defn message-dialog-data []
  (subscribe [:message-box]))

(reg-event-db
 :common/message-box-show
 (fn [db [_event-id title message]]
   (-> db
       (assoc-in [:message-box :dialog-show] true)
       (assoc-in [:message-box :title] title)
       (assoc-in [:message-box :message] message))))

(reg-event-db
 :message-box-hide
 (fn [db [_event-id]]
   (-> db
       (assoc-in [:message-box :dialog-show] false))))

(reg-sub
 :message-box
 (fn [db _query-vec]
   (-> db :message-box)))

;;;;;;;;;;;;;;;;;; Progress message dialog ;;;;;;;;;;;;

(defn progress-message-dialog-data []
  (subscribe [:progress-message-box]))

;; IMPORTANT: Need to ensure that :common/progress-message-box-hide is called for every
;; :common/progress-message-box-show. Otherwise user can not do anything on the page
(reg-event-db
 :common/progress-message-box-show
 (fn [db [_event-id title message]]
   (-> db
       (assoc-in [:progress-message-box :dialog-show] true)
       (assoc-in [:progress-message-box :title] title)
       (assoc-in [:progress-message-box :message] message))))

(reg-event-db
 :common/progress-message-box-hide
 (fn [db [_event-id]]
   (-> db
       (assoc-in [:progress-message-box :dialog-show] false))))

(reg-sub
 :progress-message-box
 (fn [db _query-vec]
   (-> db :progress-message-box)))

;;;;;;;;;;;;;;;; error-info-dialog ;;;;;;;;;;;;;;;;;;;

(defn close-error-info-dialog []
  (dispatch [:error-info-box-hide]))

(defn error-info-dialog-data []
  (subscribe [:error-info-box]))

(reg-event-db
 :common/error-info-box-show
 (fn [db [_event-id {:keys [title error-text message]}]]
   (-> db
       (assoc-in [:error-info-box :dialog-show] true)
       (assoc-in [:error-info-box :title] title)
       (assoc-in [:error-info-box :error-text] error-text)
       (assoc-in [:error-info-box :message] message))))

(reg-event-db
 :error-info-box-hide
 (fn [db [_event-id]]
   (-> db
       (assoc-in [:error-info-box :dialog-show] false))))

(reg-sub
 :error-info-box
 (fn [db _query-vec]
   (-> db :error-info-box)))

;;;;;;;;;;;;;;;;;;;;; Common snackbar ;;;;;;;;;;;;;;;;

;; See message-sanckbar and message-sanckbar-alert in onekeepass.frontend.common-components
;; TODO: 
;; Need to combine message-sanckbar and message-sanckbar-alert


(defn close-message-snackbar []
  (dispatch [:message-snackbar-close]))

(defn message-snackbar-data []
  (subscribe [:message-snackbar-data]))

(reg-event-db
 :common/message-snackbar-open
 (fn [db [_event-id message]]
   (-> db
       (assoc-in [:message-snackbar-data :open] true)
       (assoc-in [:message-snackbar-data :message] message))))

(reg-event-db
 :message-snackbar-close
 (fn [db [_event-id]]
   (-> db
       (assoc-in [:message-snackbar-data :open] false))))

(reg-sub
 :message-snackbar-data
 (fn [db _query-vec]
   (-> db :message-snackbar-data)))


(defn close-message-snackbar-alert []
  (dispatch [:message-snackbar-alert-close]))

(defn message-snackbar-alert-data []
  (subscribe [:message-snackbar-alert-data]))

#_(reg-event-db
   :common/message-snackbar-alert-open
   (fn [db [_event-id message severity]]
     (-> db
         (assoc-in [:message-snackbar-alert-data :open] true)
         (assoc-in [:message-snackbar-alert-data :severity] (if (nil? severity) "info" severity))
         (assoc-in [:message-snackbar-alert-data :message] message))))

(reg-event-db
 :common/message-snackbar-error-open
 (fn [db [_event-id message]]
   (-> db
       (assoc-in [:message-snackbar-alert-data :open] true)
       (assoc-in [:message-snackbar-alert-data :severity] "error")
       (assoc-in [:message-snackbar-alert-data :message] message))))

(reg-event-db
 :common/message-snackbar-error-close
 (fn [db [_event-id]]
   (-> db
       (assoc-in [:message-snackbar-alert-data :open] false))))

(reg-event-db
 :message-snackbar-alert-close
 (fn [db [_event-id]]
   (-> db
       (assoc-in [:message-snackbar-alert-data :open] false))))

(reg-sub
 :message-snackbar-alert-data
 (fn [db _query-vec]
   (-> db :message-snackbar-alert-data)))

;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;

;;;;;;;;;;;; Db Modification tracking ;;;;;;

;; These are the api calls implemented in tauri commands.rs
;; IMPORTANT: The name should be in snake_case as used in background.cljs invoke api calls

(def ^:private all-modiying-api-calls
  ["update_entry"
   "insert_entry"
   "clone_entry"
   ;; Need to be removed after back end api 'update_entry' is refactored to use EntryFormData struct
   "update_entry_from_form_data"
   "insert_entry_from_form_data"
   "move_entry"
   "move_entry_to_recycle_bin"
   "remove_entry_permanently"
   "upload_entry_attachment"

   "delete_history_entry_by_index"
   "delete_history_entries"

   "update_group"
   "insert_group"
   "clone_group"
   "sort_sub_groups"
   "move_group"
   "mark_group_as_category"
   "move_group_to_recycle_bin"
   "remove_group_permanently"
   "empty_trash"

   "insert_or_update_custom_entry_type"
   "delete_custom_entry_type"
   "set_db_settings"

   ;; "merge_databases" is intentionally NOT in this list. A merge call may
   ;; complete without changing the target db (merge_done = false), in which
   ;; case the save icon should stay off. The merge-complete handlers in
   ;; events/merging.cljs set save-pending themselves, gated on :merge-done.
   ;;"merge_kdbx_with_disk_version"
   "update_db_with_imported_csv"
   "remove_custom_icon"])

;; Subset of 'all-modiying-api-calls' that also triggers an auto-save when the
;; auto-save preference is enabled (issue #90). These are the actions where the
;; user finishes a form or dialog and moves on, believing the change is already
;; committed.
;;
;; Deliberately excluded:
;;   - reorganisation (move_entry, move_group, sort_sub_groups,
;;     mark_group_as_category) - cheap to redo and arrives in drag-and-drop bursts
;;   - history housekeeping (delete_history_entry*, remove_custom_icon)
;;   - every deletion (move_*_to_recycle_bin, remove_*_permanently, empty_trash) -
;;     closing a db without saving is currently the only undo for an accidental
;;     delete, and recycle-bin moves are already recoverable in-app
;;   - CSV import (update_db_with_imported_csv) - a bulk change the user reviews
;;     before committing, and a wrong column mapping is easy to produce. Same
;;     safety-net argument as the deletions above
;;
;; The cross-db (clone/move to another db) and merge paths do not come through
;; here at all. They could opt in via the trailing flag on
;; :common/db-save-pending-set, but deliberately do not - they are bulk changes,
;; and they dirty a db the user is usually not even looking at.
(def ^:private auto-save-api-calls
  ["update_entry"
   "insert_entry"
   "update_entry_from_form_data"
   "insert_entry_from_form_data"
   "clone_entry"
   "upload_entry_attachment"

   "insert_group"
   "update_group"
   "clone_group"

   "insert_or_update_custom_entry_type"
   "set_db_settings"])

(defn db-save-pending?
  "Checks whether there is any unsaved changes for the current db
  If the app-db is passed, then checking is done and returns boolean
  If no argument is passed, then a subscription is returned to use in UI
  "
  ([app-db]
   ;;(println "db-save-pending? called with app-db " (get-in-key-db app-db [:db-modification :save-pending]))
   (get-in-key-db app-db [:db-modification :save-pending]))
  ([]
   (subscribe [:db-save-pending])))

;; An event that is called from other ns to enable or disable save pending
;; 'auto-save?' is opted into by the callers whose change qualifies for auto-save
;; but does not go through :common/db-api-call-completed - the cross-db entry
;; clone/move and the merge handlers. Those dirty a db the user may not be
;; looking at, so its pending-save indicator is easy to miss entirely.
(reg-event-fx
 :common/db-save-pending-set
 (fn [{:keys [db]} [_event-id flag target-db-key auto-save?]]
   (let [db-key (if (nil? target-db-key) (active-db-key db) target-db-key)]
     (cond-> {:db (assoc-in db [db-key :db-modification :save-pending] flag)}
       (and flag auto-save?)
       (assoc :fx [[:dispatch [:tool-bar/auto-save-requested db-key]]])))))

(reg-event-fx
 :common/db-api-call-completed
 (fn [{:keys [db]} [_event-id api-name]]
   ;; (println "api-name is " api-name (contains-val? all-modiying-api-calls api-name))
   (if (contains-val? all-modiying-api-calls api-name)
     (cond-> {:db (assoc-in-key-db db [:db-modification :save-pending] true)}
       (contains-val? auto-save-api-calls api-name)
       (assoc :fx [[:dispatch [:tool-bar/auto-save-requested (active-db-key db)]]]))
     {})))

;; Receives the struct KdbxSaved
(reg-event-db
 :common/db-modification-saved
 (fn [db [_event-id {:keys [db-key database-name]}]] ;; event arg is kdbx-saved
   (let [dbs (mapv (fn [m]
                     (if (= db-key (:db-key m))
                       (assoc m :database-name database-name)
                       m)) (:opened-db-list db))
         ;; Clear the pending flag on the db that was actually saved. Auto-save
         ;; can save a non-active db (cross-db clone/move), so keying this off
         ;; the active db would clear the wrong tab's indicator
         saved-key (or db-key (active-db-key db))]
     (-> db (assoc-in [:opened-db-list] dbs)
         (assoc-in [saved-key :db-modification :save-pending] false)))))

(reg-sub
 :db-modification
 (fn [db _query-vec]
   (get-in-key-db db [:db-modification])))

(reg-sub
 :db-save-pending
 :<- [:db-modification]
 (fn [db-modification _query-vec]
   (:save-pending db-modification)))

;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;

(defn content-to-show []
  (subscribe [:common/content-to-show]))

;; content-name-kw :group-entry or :entry-history or :locked-content
(reg-event-db
 :common/show-content
 (fn [db [_event-id content-name-kw]]
   ;;(println "common/show-content called with " content-name-kw)
   (assoc-in-key-db db [:show-content] content-name-kw)))

(reg-sub
 :common/content-to-show
 (fn [db _query-vec]
   (get-in-key-db db [:show-content])))


;;;;;;;;;;;;;;;;;;;;;  Session timeout ;;;;;;;;;;;;;;;;;;;;;;;;;;;;;

(def session-timeout (atom 600000))  ;; time in milli second
(def clipboard-timeout (atom 30000)) ;; time in milli second

(defn set-session-timeout [time-in-minute]
  (let [in-timeout (str->int time-in-minute)
        in-timeout (if (nil? in-timeout) 10 in-timeout)
        in-timeout (* in-timeout 60 1000)]
    (reset! session-timeout in-timeout)))

(defn set-clipboard-timeout [time-in-seconds]
  (let [in-timeout (str->int time-in-seconds)
        in-timeout (if (nil? in-timeout) 30 in-timeout)
        in-timeout (* in-timeout 1000)]
    (reset! clipboard-timeout in-timeout)))

(defn notify-copied-to-clipboard []
  (dispatch [:common/message-snackbar-open (lstr-sm 'copiedToClipboard)]))

(defn- on-linux? []
  ;; Read os-name from app-db directly (not via subscribe) since this runs in
  ;; event/callback context, not a reactive one.
  (= (:os-name @rf-db/app-db) const/LINUX))

;; Clipboard writes are routed by OS, mirroring read/clear below:
;; - Linux: the GTK backend command (bg/write-to-clipboard-gtk). The arboard
;;   plugin falls back to X11 and times out on Wayland, and the webview's
;;   execCommand('copy') does not reliably place programmatically-copied text on
;;   the GTK clipboard (it copied nothing from the Password Generator dialog).
;; - Mac/Windows: the arboard plugin directly (bg/write-to-clipboard-plugin).
;;   The webview-native copy relies on DOM focus/selection and is silently
;;   defeated by a focus-trapping MUI dialog; the plugin writes through the
;;   native OS clipboard API and is unaffected.
;; Runs the window action chosen in App Settings -> Window Behavior after a
;; successful copy. The values match the backend's WindowActionOnCopy enum.
(defn- window-action-after-copy []
  (condp = (get-in @rf-db/app-db [:app-preference :window-action-on-copy])
    const/WINDOW_ACTION_ON_COPY_MINIMIZE
    (bg/minimize-window)

    const/WINDOW_ACTION_ON_COPY_BACKGROUND
    (bg/send-window-to-background
     (fn [api-response]
       ;; The value is already on the clipboard; a failure here should not
       ;; replace the "Copied" snackbar with an error
       (on-error api-response
                 (fn [error]
                   (js/console.warn "Send window to background failed:" error)))))

    nil))

(defn write-to-clipboard [data]
  (let [on-success (fn []
                     (notify-copied-to-clipboard)
                     (window-action-after-copy))]
    (if (on-linux?)
      (bg/write-to-clipboard-gtk data on-success)
      (bg/write-to-clipboard-plugin data on-success))))

;; On Linux the arboard-backed clipboard plugin fails (it falls back to X11 and
;; times out on Wayland), so clipboard read/clear go through the GTK backend
;; commands. Mac/Windows keep the existing plugin path unchanged.
(defn read-clipboard-text [callback-fn]
  (if (on-linux?)
    (bg/read-from-clipboard-gtk callback-fn)
    (bg/read-from-clipboard callback-fn)))

(defn- clear-clipboard []
  (if (on-linux?)
    (bg/clear-clipboard-gtk)
    (bg/clear-clipboard)))

;; Holds a sensitive value awaiting clearing. On Wayland the compositor only
;; lets the focused app modify the clipboard, so a timer-driven clear can be
;; silently dropped while we are unfocused; we then retry it when the window
;; regains focus (see clipboard-clear-on-window-focus).
(def ^:private pending-sensitive-clipboard-clear (atom nil))

(defn- clear-clipboard-if-matches
  "Clears the clipboard only if it still holds 'data', so we never clobber
   something the user copied afterwards."
  [data]
  (read-clipboard-text
   (fn [clipboard-text]
     (when (= clipboard-text data)
       (clear-clipboard)))))

(defn schedule-sensitive-clipboard-clear [data]
  (go
    (<! (timeout @clipboard-timeout))
    ;; Record as pending so a clear dropped while unfocused (Wayland) is retried
    ;; on focus-regain. Only meaningful on Linux; elsewhere the clear succeeds
    ;; immediately and the pending value is never acted on again.
    (when (on-linux?)
      (reset! pending-sensitive-clipboard-clear data))
    (clear-clipboard-if-matches data)))

(defn clipboard-clear-on-window-focus
  "Called when the main window regains focus. Retries a pending sensitive
   clipboard clear that may have been dropped while the window was unfocused
   (Wayland only allows the focused app to modify the clipboard). The
   match-check inside ensures we never clear something copied afterwards."
  []
  (when-let [data @pending-sensitive-clipboard-clear]
    (reset! pending-sensitive-clipboard-clear nil)
    (clear-clipboard-if-matches data)))

(defn write-sensitive-to-clipboard [data]
  (write-to-clipboard data)
  (schedule-sensitive-clipboard-clear data))

(defn user-action-detected []
  (dispatch [:user-action-detected]))

;; An example of using window event. As this fires when user move mouse anywhere
;; we will be using  on-click event inside "main-content"
;; (defn init-user-action-listeners []
;;   (.addEventListener js/window "mousedown" user-action-detected))

;; This is used during dev time to stop the tick loop
;; Call (reset! continue-tick false) in repl
(def continue-tick (atom true))

;;The static Date.now() method returns the number of milliseconds elapsed since January 1, 1970 00:00:00 UTC

(defn init-session-timeout-tick
  "Needs to be called once to start the periodic ticking which is required for session timeout
  Called in the main init function
  "
  []
  (go-loop []
    ;; Every 30 sec, we send the tick
    (<! (timeout 30000))
    (dispatch [:check-db-list-to-lock (js/Date.now)])
    (when @continue-tick
      (recur))))

;; Called whenever user clicks on any part of the content of the current db
(reg-event-fx
 :user-action-detected
 (fn [{:keys [db]} []]
   {:db (reset-user-action-time db (active-db-key db))}))

;; Locks all opened dbs that are timed out
;; Called periodically in the go loop
;; Each one is also locked in the backend. Marking it locked only in the UI would leave its
;; content decrypted in memory and still available to the browser extension and the SSH agent
(reg-event-fx
 :check-db-list-to-lock
 (fn [{:keys [db]} [_event-id tick]]
   (let [timed-out-keys (->> (:opened-db-list db)
                             (filter (fn [{:keys [user-action-time]}]
                                       (> (- tick user-action-time) @session-timeout)))
                             (map :db-key)
                             ;; Already locked ones need no repeated backend call on every tick
                             (remove (fn [db-key] (get-in db [db-key :locked])))
                             vec)
         db (reduce (fn [db db-key]
                      (-> db (assoc-in [db-key :locked] true)
                          (assoc-in [db-key :show-content] :locked-content)
                          (drop-entry-list-otps db-key)))
                    db timed-out-keys)]
     {:db db
      ;; For now only db-settings dialog receives this and closes if user leaves it open
      ;; and session timeout happens during that time
      :fx (into [[:dispatch [:db-settings/notify-screen-locked]]]
                (mapv (fn [db-key] [:bg-lock-kdbx [db-key]]) timed-out-keys))})))

;; Called (from tauri-events) after the backend has locked every open database
;; in response to an OS suspend/sleep signal. The backend already encrypted the
;; content in RAM, so this only reflects the locked state in the UI: mark every
;; open db locked and switch it to the lock screen.
(defn databases-locked-on-suspend []
  (dispatch [:common/lock-all-opened-dbs-on-suspend]))

(reg-event-fx
 :common/lock-all-opened-dbs-on-suspend
 (fn [{:keys [db]} [_event-id]]
   (let [db (reduce (fn [db {:keys [db-key]}]
                      (-> db (assoc-in [db-key :locked] true)
                          (assoc-in [db-key :show-content] :locked-content)
                          (drop-entry-list-otps db-key)))
                    db (:opened-db-list db))]
     {:db db
      :fx [[:dispatch [:db-settings/notify-screen-locked]]]})))

;;;;;;;;;;  Tauri shell open common calls ;;;;;;;;;;;

(reg-fx
 :common/bg-open-url
 (fn [[path]]
   (bg/open-url path
                (fn [api-response]
                  (on-error api-response)))))

(reg-fx
 :common/bg-open-file
 (fn [[path]]
   (bg/open-file path
                 (fn [api-response]
                   (on-error api-response)))))

;;;;;;;;;;;;;;;;;;;;;;;;;;  Common Dialog   ;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;

;; TODO: 
;; May be useful to use as a common dialog data store where different dialogs can 
;; store various data dialog fields 

;; We can use dialog id keyword as 'dialog-identifier' to differentiate different dialogs

;; :status -> :init :started :in-progress :error

#_(defn generic-dialog-init [dialog-identifier dialog-state]
    (dispatch [:common/dialog-init dialog-identifier dialog-state]))

#_(defn generic-dialog-show [dialog-identifier]
    (dispatch [:common/dialog-show dialog-identifier]))

#_(defn generic-dialog-close [dialog-identifier]
    (dispatch [:common/dialog-init dialog-identifier]))

#_(defn generic-dialog-update-state [dialog-identifier dialog-state]
    (dispatch [:common/dialog-update dialog-identifier dialog-state]))

#_(defn generic-dialog-state  [dialog-identifier]
    (subscribe [:common/dialog-state dialog-identifier]))

#_(defn init-dialog-map
    "Returns a map"
    []
    (-> {}
        (assoc-in [:show] false)
        (assoc-in [:status] :init)
        (assoc-in [:api-error-text] nil)
        (assoc-in [:data] {})))

#_(defn get-dialog-state [db dialog-identifier]
    (get-in db [:generic-dialog dialog-identifier] (init-dialog-map)))

#_(defn set-dialog-state [db dialog-identifier dialog-state]
    (assoc-in db [:generic-dialog dialog-identifier] dialog-state))

#_(defn set-dialog-value [db dialog-identifier kw-field-name value]
    (assoc-in db [:generic-dialog dialog-identifier kw-field-name] value))

#_(reg-event-fx
   :common/dialog-init
   (fn [{:keys [db]} [_event-id dialog-identifier {:keys [data show] :as dialog-state}]]
     (let [m (init-dialog-map)
           m (merge m dialog-state)]
       {:db (set-dialog-state db dialog-identifier m)})))

#_(reg-event-fx
   :common/dialog-update
   (fn [{:keys [db]} [_event-id dialog-identifier {:keys [data show] :as dialog-state}]]
     (let [m (get-in db [:generic-dialog dialog-identifier])
           m (merge m dialog-state)]
       {:db (set-dialog-state db dialog-identifier m)})))

#_(reg-event-fx
   :common/dialog-show
   (fn [{:keys [db]} [_event-id dialog-identifier]]
     {:db (assoc-in db [:generic-dialog dialog-identifier :show] true)}))

#_(reg-event-fx
   :common/dialog-close
   (fn [{:keys [db]} [_event-id dialog-identifier]]
     {:db (assoc-in db [:generic-dialog dialog-identifier] (init-dialog-map))}))

#_(reg-sub
   :common/dialog-state
   (fn [db [_event-id dialog-identifier]]
     (get-in db [:generic-dialog dialog-identifier])))

;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;

(comment
  (-> @re-frame.db/app-db keys)
  (reset! continue-tick false)

  (def db-key (:current-db-file-name @re-frame.db/app-db))

  (-> @re-frame.db/app-db (get db-key) keys))
