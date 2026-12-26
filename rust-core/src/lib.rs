#![allow(non_snake_case)]
use std::ffi::c_void;

type JNIEnv = *mut c_void;
type JObject = *mut c_void;
type JInt = i32;
type JFloat = f32;

#[no_mangle]
pub extern "system" fn Java_com_rustos_launcher_RustCore_nativeSnapTarget(
    _env: JNIEnv, _this: JObject, current_page: JInt, scroll_page: JFloat,
    velocity_x: JFloat, min_fling: JInt, page_count: JInt,
) -> JInt {
    snap_target(current_page, scroll_page, velocity_x, min_fling, page_count)
}

#[no_mangle]
pub extern "system" fn Java_com_rustos_launcher_RustCore_nativeGestureDirection(
    _env: JNIEnv, _this: JObject, dx: JFloat, dy: JFloat, threshold: JFloat,
) -> JInt { gesture_direction(dx, dy, threshold) }

#[no_mangle]
pub extern "system" fn Java_com_rustos_launcher_RustCore_nativeCategoryCode(
    _env: JNIEnv, _this: JObject, category: JInt, flags: JInt,
) -> JInt { category_code(category, flags) }

#[no_mangle]
pub extern "system" fn Java_com_rustos_launcher_RustCore_nativePageCount(
    _env: JNIEnv, _this: JObject, item_count: JInt, columns: JInt, rows: JInt,
) -> JInt { page_count(item_count, columns, rows) }

#[no_mangle]
pub extern "system" fn Java_com_rustos_launcher_RustCore_nativePageForIndex(
    _env: JNIEnv, _this: JObject, index: JInt, columns: JInt, rows: JInt,
) -> JInt { page_for_index(index, columns, rows) }

#[no_mangle]
pub extern "system" fn Java_com_rustos_launcher_RustCore_nativeMoveTarget(
    _env: JNIEnv, _this: JObject, current: JInt, step: JInt, visible_count: JInt,
) -> JInt { move_target(current, step, visible_count) }

#[no_mangle]
pub extern "system" fn Java_com_rustos_launcher_RustCore_nativeClampPage(
    _env: JNIEnv, _this: JObject, page: JInt, count: JInt,
) -> JInt { clamp_page(page, count) }

// Pure Rust domain logic. The Android layer remains responsible for platform APIs.
fn snap_target(current: i32, scroll: f32, velocity: f32, min_fling: i32, count: i32) -> i32 {
    let near = if scroll.is_finite() { scroll.round() as i32 } else { current };
    let threshold = (min_fling.max(1) as f32) * 6.0;
    let target = if velocity.abs() < threshold { near }
        else if velocity < 0.0 { current.saturating_add(1) }
        else { current.saturating_sub(1) };
    clamp_page(target, count)
}
fn gesture_direction(dx: f32, dy: f32, threshold: f32) -> i32 {
    let t = if threshold.is_finite() { threshold.max(1.0) } else { 1.0 };
    if dx.abs() >= t && dx.abs() > dy.abs() * 1.35 { if dx < 0.0 { 1 } else { 2 } }
    else if dy.abs() >= t && dy.abs() > dx.abs() * 1.35 { if dy < 0.0 { 3 } else { 4 } }
    else { 0 }
}
// Android ApplicationInfo categories: game=0, audio=1, video=2, image=3, social=4, other= -1.
fn category_code(category: i32, flags: i32) -> i32 {
    const FLAG_IS_GAME: i32 = 1 << 1; // ApplicationInfo.FLAG_IS_GAME
    if category == 0 || flags & FLAG_IS_GAME != 0 { 1 } // Games
    else if category == 4 { 2 } // Social
    else if category == 1 || category == 2 || category == 3 { 3 } // Media
    else { 0 } // Other
}
fn page_count(items: i32, columns: i32, rows: i32) -> i32 {
    let capacity = columns.max(1).saturating_mul(rows.max(1));
    (items.max(0).saturating_add(capacity - 1) / capacity).max(1)
}
fn page_for_index(index: i32, columns: i32, rows: i32) -> i32 {
    let capacity = columns.max(1).saturating_mul(rows.max(1));
    index.max(0) / capacity
}
fn move_target(current: i32, step: i32, visible_count: i32) -> i32 {
    let target = current.saturating_add(step.signum());
    if current < 0 || current >= visible_count || target < 0 || target >= visible_count { -1 } else { target }
}
fn clamp_page(page: i32, count: i32) -> i32 { page.clamp(0, count.max(1) - 1) }

#[cfg(test)]
mod tests {
    use super::*;
    #[test] fn diagonal_gesture_is_rejected() { assert_eq!(gesture_direction(40.0,35.0,30.0),0); }
    #[test] fn page_target_is_clamped() { assert_eq!(snap_target(0,-2.0,-1000.0,50,4),1); }
    #[test] fn category_mapping_is_stable() { assert_eq!(category_code(4,0),2); assert_eq!(category_code(0,0),1); }
    #[test] fn pagination_handles_empty_and_full_grids() { assert_eq!(page_count(0,4,5),1); assert_eq!(page_count(41,4,5),3); }
    #[test] fn index_maps_to_page() { assert_eq!(page_for_index(20,4,5),1); }
    #[test] fn move_target_rejects_edges() { assert_eq!(move_target(0,-1,3),-1); assert_eq!(move_target(1,1,3),2); }
}
