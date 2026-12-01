import flet as ft

from version import APP_NAME, APP_VERSION


def main(page: ft.Page):
    page.title = APP_NAME
    page.add(ft.SafeArea(content=ft.Text(f"{APP_NAME} {APP_VERSION} is warming up.")))


ft.run(main)
