#![cfg_attr(
    all(not(debug_assertions), target_os = "windows"),
    windows_subsystem = "windows"
)]

mod app_paths;
mod app_preference;
mod app_state;
mod auto_open;
#[cfg(not(feature = "mas-build"))]
mod auto_type;
mod biometric;
mod browser_service;
#[cfg(target_os = "linux")]
mod clipboard;
mod commands;
mod constants;
mod db_file_watcher;
mod file_util;
mod key_secure;
mod mas;
mod menu;
mod pass_phrase;
mod power_monitor;
mod remote_storage;
mod sandbox;
mod ssh_agent;
mod translation;
#[cfg(not(feature = "mas-build"))]
mod updater;
mod window_behavior;
// mod callback_service_provider;

use constants::event_action_names::*;
use constants::event_names::*;

use log::info;
use tauri::Emitter;
use tauri::Manager;

pub type Result<T> = std::result::Result<T, String>;

#[derive(Clone, serde::Serialize)]
// Payload to send to the UI layer
struct WindowEventPayload {
    action: String,
    focused: Option<bool>,
    file_path: Option<String>,
}

impl WindowEventPayload {
    fn new(action: &str) -> Self {
        Self {
            action: action.to_string(),
            focused: None,
            file_path: None,
        }
    }
}

fn main() {
    // WebKitGTK's DMA-BUF renderer fails on some Linux graphics stacks (NVIDIA
    // proprietary drivers, VMs with limited 3D acceleration), leaving the webview
    // blank while the rest of the app works. Must be set before the webview is
    // created. See https://github.com/tauri-apps/tauri/issues/9394
    #[cfg(target_os = "linux")]
    std::env::set_var("WEBKIT_DISABLE_DMABUF_RENDERER", "1");

    // Ubuntu's GNOME session lists appmenu-gtk-module in GTK_MODULES. With it
    // loaded, attaching the window menu recurses until the main thread's stack
    // overflows and the app aborts before any window shows. Drop just that
    // module; GNOME has no global menu, so nothing is lost there.
    // See https://github.com/tauri-apps/muda/issues/411
    #[cfg(target_os = "linux")]
    if let Ok(modules) = std::env::var("GTK_MODULES") {
        let kept: Vec<&str> = modules
            .split(':')
            .filter(|m| *m != "appmenu-gtk-module")
            .collect();
        std::env::set_var("GTK_MODULES", kept.join(":"));
    }

    // Need to create 'context' here before building the app so that we can load language translation files
    // for the current prefered language from the resource dir in order to prepare Menus
    let context = tauri::generate_context!();

    // on_window_event - Registers a window event handler for all windows
    // Instead of using this, we register window events in App.run closure
    // See below

    let app = tauri::Builder::default()
        .plugin(tauri_plugin_dialog::init())
        .plugin(tauri_plugin_clipboard_manager::init())
        .plugin(tauri_plugin_global_shortcut::Builder::new().build())
        .plugin(tauri_plugin_process::init())
        .plugin(tauri_plugin_shell::init())
        .manage(app_state::AppState::new())
        .setup(|app| {
            app_state::init_app(app);
            // Lock (encrypt in RAM) all open databases when the OS is about to
            // sleep, before the memory image can hit a hibernation file.
            power_monitor::start(app.app_handle());
            Ok(menu::build_menus(app.app_handle())?)
        })
        // .on_window_event(|event| match event.event() {
        //   tauri::WindowEvent::Focused(focused) => {
        //     if !focused {
        //     } else {
        //     }
        //   }
        //   _ => {}
        // })
        // .menu(menu::get_app_menu(menu_translation))
        .on_menu_event(|app_handle, menu_event| {
            let _ = menu::handle_menu_events(app_handle, &menu_event);
        })
        .invoke_handler(tauri::generate_handler![
            // Sorted alphabetically
            commands::acknowledge_db_file_change,
            #[cfg(target_os = "windows")]
            commands::activate_menu_shortcut,
            #[cfg(not(feature = "mas-build"))]
            commands::active_window_to_auto_type,
            commands::add_custom_icon_from_file,
            commands::add_custom_icon_from_url,
            commands::analyzed_password,
            commands::authenticate_with_biometric,
            commands::auto_open_group_uuid,
            commands::browser_ext_pick_install_dir,
            commands::browser_ext_manifest_statuses,
            commands::browser_ext_use_user_permission,
            commands::safari_extension_state,
            commands::safari_extension_show_settings,
            #[cfg(not(feature = "mas-build"))]
            commands::check_for_updates,
            commands::clear_csv_data_cache,
            commands::csv_import_profiles,
            commands::csv_import_profile_mapping,
            commands::clear_recent_files,
            #[cfg(target_os = "linux")]
            commands::clipboard_clear,
            #[cfg(target_os = "linux")]
            commands::clipboard_get_text,
            #[cfg(target_os = "linux")]
            commands::clipboard_set_text,
            commands::clone_entry,
            commands::close_kdbx,
            commands::collect_entry_group_tags,
            commands::combined_category_details,
            commands::create_kdbx,
            commands::create_new_db_with_imported_csv,
            commands::delete_custom_entry_type,
            commands::delete_history_entries,
            commands::delete_history_entry_by_index,
            commands::empty_trash,
            commands::entry_form_current_otp,
            commands::entry_form_current_otps,
            commands::entry_list_current_otps,
            commands::entry_summary_data,
            commands::entry_type_headers,
            commands::export_as_xml,
            commands::export_main_content_as_xml,
            commands::find_entries,
            commands::form_otp_url,
            commands::generate_key_file,
            commands::generate_password_phrase,
            commands::get_custom_icon_data,
            commands::get_db_settings,
            commands::get_entry_form_data_by_id,
            commands::get_group_by_id,
            commands::groups_summary_data,
            commands::history_entries_summary,
            commands::history_entry_by_index,
            commands::import_csv_file,
            commands::insert_entry_from_form_data,
            commands::insert_group,
            commands::insert_or_update_custom_entry_type,
            commands::init_timers,
            commands::is_path_exists,
            commands::kdbx_context_statuses,
            commands::list_custom_icons,
            commands::load_custom_svg_icons,
            commands::load_language_translations,
            commands::load_kdbx,
            commands::lock_kdbx,
            commands::mark_group_as_category,
            commands::menu_action_requested,
            commands::merge_databases,
            commands::merge_kdbx_with_disk_version,
            // commands::menu_titles_change_requested,
            commands::clone_entry_to_other_db,
            commands::move_entry,
            commands::move_entry_to_other_db,
            commands::move_entry_to_recycle_bin,
            commands::move_group,
            commands::move_group_to_other_db,
            commands::move_group_to_recycle_bin,
            commands::clone_group,
            commands::new_blank_group,
            commands::new_entry_form_data,
            commands::open_all_auto_open_dbs,
            #[cfg(not(feature = "mas-build"))]
            commands::parse_auto_type_sequence,
            #[cfg(not(feature = "mas-build"))]
            commands::platform_window_titles,
            commands::read_and_verify_db_file,
            commands::read_app_preference,
            commands::read_text_file,
            commands::reload_kdbx,
            commands::remove_custom_icon,
            commands::remove_entry_permanently,
            commands::remove_group_permanently,
            commands::remove_recent_file,
            commands::resolve_auto_open_properties,
            commands::rs_acknowledge_remote_change,
            commands::rs_check_remote_modified,
            commands::rs_connect_and_retrieve_root_dir,
            commands::rs_connect_by_id_and_retrieve_root_dir,
            commands::rs_create_kdbx,
            commands::rs_get_remote_storage_config,
            commands::rs_list_kdbx_source_connections,
            commands::rs_list_sub_dir,
            commands::rs_merge_with_remote,
            commands::rs_read_kdbx,
            commands::rs_save_kdbx,
            commands::save_all_modified_dbs,
            commands::save_as_kdbx,
            commands::open_attachment_temp_file,
            commands::save_attachment_as_temp_file,
            commands::save_attachment_as,
            commands::save_kdbx,
            commands::save_to_db_file,
            commands::score_password,
            commands::search_term,
            commands::set_active_db_key,
            commands::set_db_settings,
            commands::set_entry_custom_icon,
            commands::set_group_custom_icon,
            // commands::send_sequence_to_winow,
            // commands::send_sequence_to_winow_sync,
            #[cfg(not(feature = "mas-build"))]
            commands::send_sequence_to_winow_async,
            commands::sort_sub_groups,
            // commands::standard_paths,
            commands::ssh_agent_status,
            commands::ssh_agent_sign_confirm_result,
            commands::start_ssh_agent,
            commands::stop_ssh_agent,
            commands::start_polling_entry_otp_fields,
            commands::stop_polling_entry_otp_fields,
            commands::stop_polling_all_entries_otp_fields,
            commands::supported_biometric_type,
            commands::svg_file,
            commands::system_info_with_preference,
            commands::send_window_to_background,
            // commands::tokio_runtime_shutdown,
            // commands::tokio_runtime_start,
            commands::unlock_kdbx,
            commands::unlock_kdbx_on_biometric_authentication,
            commands::unlock_kdbx_with_biometric,
            commands::update_browser_ext_support_preference,
            commands::update_db_with_imported_csv,
            commands::update_entry_from_form_data,
            commands::update_group,
            commands::upload_entry_attachment,
            commands::update_preference,
            // This is a test command that may be used to experiment any backend call during dev time
            // commands::test_call,
            // commands::test_simulate_verified_flag_preference,
            // commands::test_simulate_run_verifier,
        ])
        .build(context)
        .expect("error while building tauri application");

    // App is built and now the app
    app.run(|app_handle, e| match e {
        tauri::RunEvent::Ready => {
            info!(
                "All webview windows are {:?}",
                app_handle.webview_windows().keys()
            );
            info!("Application is ready");
        }

        tauri::RunEvent::WindowEvent { label, event, .. } => {
            match event {
                tauri::WindowEvent::Focused(focused) => {
                    let app_handle = app_handle.clone();
                    // window label will be 'main' for now as we have only
                    // one window
                    let window = app_handle.get_webview_window(&label).unwrap();
                    let mut wr = WindowEventPayload::new(WINDOW_FOCUS_CHANGED);
                    wr.focused = Some(focused);
                    let _r = window.emit(MAIN_WINDOW_EVENT, wr);
                }
                tauri::WindowEvent::CloseRequested { api, .. } => {
                    info!(
                        "Window event is CloseRequested and will not be closed for window {}",
                        label
                    );
                    let app_handle = app_handle.clone();
                    let window = app_handle.get_webview_window(&label).unwrap();
                    // The Window CloseRequested event is in turn sent to the UI layer
                    // so that user can be informed for any saved changes before quiting
                    // See onekeepass.frontend.events.tauri-events/handle-main-window-event
                    let _r =
                        window.emit(MAIN_WINDOW_EVENT, WindowEventPayload::new(CLOSE_REQUESTED));
                    // "Main Window close requested"
                    // use the exposed close api, and prevent the event loop to close
                    // The window will be closed when UI side finally send the "Quit" event
                    api.prevent_close();
                }
                tauri::WindowEvent::DragDrop(tauri::DragDropEvent::Drop { paths, .. }) => {
                    // Find the first .kdbx file in the dropped paths
                    if let Some(kdbx_path) = paths.iter().find(|p| {
                        p.extension()
                            .map(|ext| ext.eq_ignore_ascii_case("kdbx"))
                            .unwrap_or(false)
                    }) {
                        let app_handle = app_handle.clone();
                        let window = app_handle.get_webview_window(&label).unwrap();
                        let mut payload = WindowEventPayload::new(FILE_DROP);
                        payload.file_path = Some(kdbx_path.to_string_lossy().to_string());
                        let _r = window.emit(MAIN_WINDOW_EVENT, payload);
                    }
                }
                _ => {}
            }
        }

        _ => {}
    })
}
